#!/usr/bin/env ruby
# frozen_string_literal: true
# SPDX-License-Identifier: GPL-3.0-only

require "cgi"
require "json"
require "open3"
require "optparse"
require "timeout"
require "tmpdir"

module ShellGate
  # The pin predates the shell. CI passes the merge base with the PR's actual target.
  BASE = "9139d8c8"
  MOCKUP = "documentation/mockups/pass2d.html"
  APP_COLORS = "core/ui/design-tokens/src/commonMain/kotlin/io/github/stslex/workeeper/core/ui/design/AppColorTokens.kt"
  RUNTIME_VARS = %w[--sx].freeze
  BALANCED_TAGS = %w[section div button svg span].freeze
  NB_REQUIRED_VARIANT = "track"
  NB_REJECTED_VARIANTS = {
    "plain" => "the untracked variant — rejected on the stage-5 gate-0 device pass (§26, Bottom navigation)"
  }.freeze
  DEFAULT_SCREEN = "s-live"
  PROBE_TARGETS = %w[s-nav s-list].freeze
  WINDOW_SIZE = "420,900"
  VIRTUAL_TIME_BUDGET = 8000
  PROBE_TIMEOUT_S = 90
  CHROME_CANDIDATES = %w[chromium chromium-browser google-chrome google-chrome-stable chrome].freeze

  class GateError < StandardError; end

  class Report
    attr_reader :rows

    def initialize
      @rows = []
    end

    def add(num, name, ok, note, detail = [])
      @rows << [num, name, ok, note, detail]
    end

    def failed
      @rows.any? { |_, _, ok, _, _| !ok }
    end
  end

  def self.repo_root
    File.expand_path("../..", __dir__)
  end

  def self.git(root, *args)
    out, err, status = Open3.capture3("git", *args, chdir: root)
    raise GateError, "shell_gate: git #{args.join(' ')} failed:\n#{err.strip}" unless status.success?

    out.force_encoding("UTF-8").gsub(/\r\n?/, "\n")
  end

  def self.read_blob(root, ref, path)
    git(root, "show", "#{ref}:#{path}")
  end

  def self.read_target(root, target, path)
    return read_blob(root, target, path) if target

    File.read(File.join(root, path), encoding: "UTF-8").gsub(/\r\n?/, "\n")
  end

  def self.balanced_block(src, opening, tokens, start_token)
    start = src.index(opening)
    return unless start

    block = src[start..-1]
    depth = 0
    block.scan(tokens) do |token|
      depth += token == start_token ? 1 : -1
      return block[0...Regexp.last_match.end(0)] if depth.zero?
    end
    nil
  end

  def self.css_block(src, selector)
    balanced_block(src, /#{Regexp.escape(selector)}\s*\{/, /[{}]/, "{")
  end

  def self.tools_block(src)
    balanced_block(src, '<div class="tools">', %r{<div\b|</div>}, "<div")
  end

  def self.open_tags(src)
    src.scan(%r{<([A-Za-z][A-Za-z0-9]*)((?:\s+[^<>]*?)?)/?>}).map do |tag, raw|
      [tag.downcase, raw.scan(/([A-Za-z_:][-A-Za-z0-9_:.]*)\s*=\s*"([^"]*)"/).to_h]
    end
  end

  def self.normalize_hex6(value)
    digits = value.strip.sub(/\A#+/, "")
    digits = digits.chars.map { |c| c * 2 }.join if digits.length == 3
    digits.upcase if digits.match?(/\A[0-9a-fA-F]{6}\z/)
  end

  def self.hex_to_rgb_css(value)
    hex = normalize_hex6(value)
    "rgb(#{hex.scan(/../).map(&:hex).join(', ')})" if hex
  end

  def self.extract_props(src)
    src.scan(/(--[A-Za-z0-9_-]+)\s*:\s*([^;]+);/).to_h.transform_values(&:strip)
  end

  def self.extract_hex_props(src)
    extract_props(src).transform_values { |v| normalize_hex6(v) }.compact
  end

  def self.extract_kt_color_constants(src)
    dark = {}
    light = {}
    pattern = /(?:private )?const val (DARK|LIGHT)_([A-Z0-9_]+)\s*:\s*Long\s*=\s*0x([0-9A-Fa-f]{6,8})/
    src.scan(pattern) do |theme, name, digits|
      table = theme == "DARK" ? dark : light
      table[digits[-6, 6].upcase] = "#{theme}_#{name}"
    end
    [dark, light]
  end

  def self.check_1_root_identical(rep, base_src, tgt_src, allow_root_change)
    parts = []
    detail = []
    changes = Hash.new { |hash, name| hash[name] = [] }
    ok = true
    { ":root" => "dark", "body.light" => "light" }.each do |selector, theme|
      before = css_block(base_src, selector)
      after = css_block(tgt_src, selector)
      if !before || !after
        ok = false
        parts << "#{selector}: MISSING in #{before ? 'TARGET' : 'BASE'}"
      elsif before == after
        parts << "#{selector}: identical (#{after.length} bytes)"
      elsif !allow_root_change
        ok = false
        parts << "#{selector}: CHANGED"
        old_lines = before.lines.map(&:strip).reject(&:empty?)
        new_lines = after.lines.map(&:strip).reject(&:empty?)
        detail << "  #{selector}:"
        (old_lines - new_lines).each { |line| detail << "    - #{line}" }
        (new_lines - old_lines).each { |line| detail << "    + #{line}" }
      else
        old_props = extract_props(before)
        new_props = extract_props(after)
        changed = (old_props.keys | new_props.keys).reject { |name| old_props[name] == new_props[name] }
        changed.each do |name|
          changes[name] << "    #{theme} #{name}: #{old_props.fetch(name, '(absent)')} → #{new_props.fetch(name, '(absent)')}"
        end
        parts << "#{selector}: #{changed.length} propert#{changed.length == 1 ? 'y' : 'ies'} changed"
      end
    end

    if allow_root_change
      unnamed = changes.keys - allow_root_change
      unchanged = allow_root_change.uniq - changes.keys
      ok = false unless unnamed.empty? && unchanged.empty?
      unnamed.sort.each { |name| detail << "    UNNAMED change: #{name} changed but was not passed to --allow-root-change" }
      unchanged.sort.each do |name|
        detail << "    NAMED but unchanged: --allow-root-change named #{name}, but its value is " \
                  "identical between BASE and TARGET in every block"
      end
      if unnamed.empty? && unchanged.empty? && !changes.empty?
        detail << "    allowed changes:"
        changes.keys.sort.each { |name| detail.concat(changes[name]) }
      end
    end
    rep.add(1, ":root byte-identical (or declared via --allow-root-change)", ok, parts.join("; "), detail)
  end

  def self.check_2_vars_defined(rep, tgt_src)
    root = css_block(tgt_src, ":root").to_s
    defined = root.scan(/(--[A-Za-z0-9_-]+)\s*:/).flatten.uniq
    used = tgt_src.scan(/var\(\s*(--[A-Za-z0-9_-]+)/).flatten.uniq
    undefined = (used - defined - RUNTIME_VARS).sort
    note = "#{used.size} used, #{defined.size} defined in :root, #{RUNTIME_VARS.size} runtime-set"
    note += ", UNDEFINED: #{undefined.join(', ')}" unless undefined.empty?
    rep.add(2, "no undefined var(--x)", undefined.empty?, note,
            undefined.map { |name| "    #{name} is used but never defined in :root" })
  end

  def self.check_3_no_new_hex(rep, diff, allow_root_change)
    added = diff.lines(chomp: true).grep(/^\+(?!\+\+)/).map { |line| line[1..-1] }
    details = []
    added.each_with_index do |line, index|
      # Check 1 audits every declaration. Other hex literals on the same line still count.
      scanned = allow_root_change ? line.gsub(/--[A-Za-z0-9_-]+\s*:\s*[^;]+;/, "") : line
      scanned.scan(/#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{4}|[0-9a-fA-F]{3})\b/) do |hex|
        details << "    added line #{index + 1}: #{hex}  in  #{line.strip[0, 110]}"
      end
    end
    note = "#{added.size} added lines inspected, "
    note += details.empty? ? "0 hex literals" : "#{details.size} hex literal(s) found"
    note += "; custom-property declarations excluded from the scan under --allow-root-change (check 1 audits those)" if allow_root_change
    rep.add(3, "no new hex literal", details.empty?, note, details)
  end

  def self.check_4_tags_balanced(rep, src)
    bad = []
    parts = BALANCED_TAGS.map do |tag|
      opened = src.scan(%r{<#{tag}[\s>/]}).length
      closed = src.scan(%r{</#{tag}>}).length
      if opened != closed
        bad << "    <#{tag}> opened #{opened} times, closed #{closed} times (#{format('%+d', opened - closed)})"
      end
      "#{tag} #{opened}/#{closed}"
    end
    rep.add(4, "tags balanced", bad.empty?, parts.join(" "), bad)
  end

  def self.check_5_switcher_complete(rep, src)
    sections = open_tags(src).map { |tag, attrs| attrs["id"] if tag == "section" }.compact.grep(/^s-/).uniq
    tools = tools_block(src)
    unless tools
      rep.add(5, "switcher complete", false, "the .tools div is missing entirely",
              ['    <div class="tools"> not found — nothing can switch screens'])
      return
    end
    buttons = open_tags(tools).map { |tag, attrs| attrs["data-s"] if tag == "button" }.compact.uniq
    detail = (sections - buttons).sort.map { |id| "    section ##{id} has no .tools button pointing at it" }
    (buttons - sections).sort.each do |id|
      detail << "    .tools button data-s=\"#{id}\" points at a section that does not exist"
    end
    note = "#{sections.size} sections, #{buttons.size} switcher buttons, "
    note += detail.empty? ? "sets equal both ways" : "#{detail.size} mismatch(es)"
    rep.add(5, "switcher complete", detail.empty?, note, detail)
  end

  def self.check_6_one_default_screen(rep, src)
    ids = []
    open_tags(src).each do |tag, attrs|
      ids << attrs.fetch("id", "<#{tag}> with no id") if (%w[screen on] - attrs["class"].to_s.split).empty?
    end
    ok = ids == [DEFAULT_SCREEN]
    found = ids.join(", ")
    found = "(none)" if found.empty?
    note = ids.length == 1 ? "the default screen is ##{ids.first}" : "#{ids.length} elements carry `screen on`: #{found}"
    detail = ok ? [] : ["    expected exactly one `screen on`, on ##{DEFAULT_SCREEN}; found: #{found}"]
    rep.add(6, "one default screen, and it is ##{DEFAULT_SCREEN}", ok, note, detail)
  end

  def self.check_10_nav_variant_consistent(rep, src)
    bars = src.scan(/<div class="(nb[^"]*)"/).flatten
    fails = []
    if bars.empty?
      fails << "    no `.nb` is drawn anywhere — this check has nothing to compare and would otherwise pass vacuously"
    end
    bars.each do |classes|
      parts = classes.split
      unless parts.include?(NB_REQUIRED_VARIANT)
        fails << "    `.#{classes}` is missing the normative `#{NB_REQUIRED_VARIANT}` variant"
      end
      NB_REJECTED_VARIANTS.each do |rejected, why|
        fails << "    `.#{classes}` carries `#{rejected}` — #{why}" if parts.include?(rejected)
      end
    end
    variants = bars.map { |classes| classes.split.sort.join(" ") }.uniq.sort
    rep.add(10, "nav bar drawn in one variant everywhere", fails.empty?,
            "#{bars.size} bar(s) drawn, #{variants.size} distinct variant(s): " +
              variants.map { |v| ".#{v}" }.join("; "), fails)
  end

  HAIR_S_REASON = <<'REASON'.chomp.freeze
EXPIRED, AND KEPT ONLY UNTIL THE PALETTE DECISION LANDS. The recorded reason was that the slots that would take it are enabled-control-outline borders owing 3:1 under WCAG 1.4.11, which hair-s's 1.12-1.52:1 cannot clear, so the app ships *_CONTROL_OUTLINE instead (B19) — and on the since-removed claim that borderSubtle covers every decorative stroke in the app. That clause stopped being true when the v3 list row landed: the 88dp row is RULED with --hair-s (.row border-bottom), a decorative stroke borderSubtle does not cover — borderSubtle is --hair, a different value. A named exception is valid only while its reason holds; this one's has stopped. See all-trainings-extraction.md D3
REASON
  TOKEN_PARITY_EXCEPTIONS = { ["--hair-s", "2B333B"] => HAIR_S_REASON, ["--hair-s", "D2D7DD"] => HAIR_S_REASON }.freeze

  PROBE_JS = <<'JAVASCRIPT'.chomp.freeze

<script>
(function () {
  var R = { stage: 'init', targets: {}, pill: {}, fab: {}, tokens: {} };

  function emit() {
    try {
      document.body.setAttribute(
        'data-probe', btoa(unescape(encodeURIComponent(JSON.stringify(R)))));
    } catch (e) {
      document.body.setAttribute('data-probe-error', String(e));
    }
  }

  function run() {
    var rootCS = getComputedStyle(document.documentElement);
    R.tokens.rust = rootCS.getPropertyValue('--rust').trim();
    R.tokens.max = rootCS.getPropertyValue('--max').trim();

    // The switcher buttons are asserted BEFORE anything is clicked, and reported under their own name.
    // Deleting the s-nav button breaks check 5 AND removes what this probe clicks; without this the
    // gate would report "pill zero-width" for a fault that is a missing button, and misdirect whoever
    // reads the red a year from now.
    var btn = {};
    __TARGETS__.forEach(function (id) {
      btn[id] = document.querySelector('.tools button[data-s="' + id + '"]');
      R.targets[id] = !!btn[id];
    });
    if (__TARGETS__.some(function (id) { return !btn[id]; })) {
      R.stage = 'switcher-target-missing';
      emit();
      return;
    }

    /* ---- check 7: the nav pill renders and tracks ---- */
    var secNav = document.getElementById('s-nav');
    R.pill.sectionPresent = !!secNav;
    if (!secNav) { R.stage = 'no-s-nav-section'; emit(); return; }

    // If #s-nav were the default screen the check could not discriminate — that is precisely the
    // configuration under which the escape hid. Record it so a vacuous pass is impossible.
    R.pill.defaultAtLoad = secNav.classList.contains('on');

    btn['s-nav'].click();
    R.pill.reached = secNav.classList.contains('on');

    // Structural, not by id — and that is load-bearing, not a style choice. This probe reads
    // TARGET's bytes via `git show <ref>:path`, which can be a ref from years before today's
    // markup; an id selector is a bet that whatever the nav pill was called at every ref this
    // gate must still discriminate against matches what it is called today, and that bet has
    // already been lost once (the collapse from three drawn nav variants to one renamed the
    // surviving one's ids, which silently turned the f52462c7 known-negative from "pill
    // measures 0px wide" into "no pill element found" — a different, weaker failure than the
    // one this check exists to prove). `#s-nav .ind` has no such dependency: verified unique at
    // both HEAD and f52462c7 (one `.ind` inside `#s-nav` at each — `#s-chart` has the chart tab
    // indicator, its own unrelated `.ind`, which is why the scope to `#s-nav` is required, not
    // optional). If a future edit needs two `.ind` elements inside `#s-nav` at once, this
    // selector stops being unique and this comment is the warning that should stop you before
    // the gate does.
    var ind = secNav.querySelector('.ind'), bar = ind && ind.closest('.nb');
    R.pill.elementsPresent = !!(bar && ind);
    if (!bar || !ind) { R.stage = 'no-pill-elements'; emit(); return; }

    // DO NOT REMOVE. Under --virtual-time-budget no compositor frames are produced and
    // requestAnimationFrame is effectively dead (measured: 12 ticks in 22 virtual seconds), so a
    // transition is sampled once and then never advances. Any read taken while one is in flight comes
    // back frozen at that first sample — measured: a 340ms transform transition still reporting
    // matrix(1,0,0,1,7.6446,0) twelve virtual seconds later, and a border-radius still reporting 18px
    // 8.8 virtual seconds after the class that changes it to 28px was applied. This is not a colour
    // problem: EVERY transitioned property is affected, geometry included. The reading you get without
    // this line is the element's true PRE-interaction style, so it looks like a legitimate measurement
    // rather than an instrument failure — it produced two false alarms in one session, a morph
    // reported as not firing and a theme reported as not applying. Kill the transition, then measure.
    ind.style.transition = 'none';

    var barLeft = bar.getBoundingClientRect().left;
    R.pill.w1 = ind.offsetWidth;
    R.pill.x1 = Math.round((ind.getBoundingClientRect().left - barLeft) * 100) / 100;

    var tabs = [].slice.call(bar.querySelectorAll('button'));
    var cur = bar.querySelector('button.on');
    var other = null;
    for (var i = 0; i < tabs.length; i++) { if (tabs[i] !== cur) { other = tabs[i]; break; } }
    R.pill.tabCount = tabs.length;
    if (!other) { R.stage = 'no-second-tab'; emit(); return; }

    R.pill.targetX = other.offsetLeft;
    other.click();
    R.pill.w2 = ind.offsetWidth;
    R.pill.x2 = Math.round((ind.getBoundingClientRect().left - bar.getBoundingClientRect().left) * 100) / 100;

    /* ---- check 8: the FAB morph fires ---- */
    btn['s-list'].click();
    var secList = document.getElementById('s-list');
    R.fab.reached = !!(secList && secList.classList.contains('on'));

    var fab = document.getElementById('morphA');
    var sel = document.getElementById('selBtn');
    R.fab.present = !!fab;
    R.fab.togglePresent = !!sel;
    if (!fab || !sel) { R.stage = 'no-fab-or-toggle'; emit(); return; }

    // Structural, not by class — and load-bearing for the same reason the pill selector is.
    // This probe reads TARGET's bytes at refs years apart, and the morphed glyph's class is a
    // NAME THAT CARRIES A DECISION: it was `.gtrash` while the morph was believed destructive,
    // and the archive ruling renames it. A class selector would have silently degraded the
    // f52462c7 known negative from "the pill measures 0px" to "no fab glyphs" the moment the
    // rename landed — a weaker failure wearing the same red, which has already happened once in
    // this arc with nb2/ind2. Verified unique at both refs: `#morphA` holds exactly two <svg>
    // children, resting first and morphed second, at HEAD and at f52462c7 alike.
    var glyphs = fab.querySelectorAll('svg');
    var gp = glyphs[0], gt = glyphs[1];
    R.fab.glyphsPresent = glyphs.length === 2 && !!(gp && gt);
    if (!R.fab.glyphsPresent) { R.stage = 'no-fab-glyphs'; emit(); return; }

    // DO NOT REMOVE — same reason as the pill above. Set BEFORE the baseline read: a computed read
    // taken while a transition is armed poisons every later read of that property.
    fab.style.transition = 'none';

    function sample() {
      var cs = getComputedStyle(fab);
      return {
        radius: cs.borderTopLeftRadius,
        bg: cs.backgroundColor,
        fg: cs.color,
        rest: getComputedStyle(gp).display,
        alt: getComputedStyle(gt).display,
        cls: fab.className
      };
    }

    R.fab.before = sample();
    sel.click();              // the real handler: toggleSel()
    R.fab.after = sample();

    R.stage = 'complete';
    emit();
  }

  function boot() { setTimeout(function () { try { run(); } catch (e) {
    R.stage = 'threw: ' + (e && e.message ? e.message : String(e)); emit(); } }, 250); }

  if (document.readyState === 'complete') { boot(); }
  else { window.addEventListener('load', boot); }
})();
</script>
</body>
JAVASCRIPT

  def self.find_browser
    CHROME_CANDIDATES.each do |name|
      ENV.fetch("PATH", "").split(File::PATH_SEPARATOR).each do |directory|
        path = File.join(directory, name)
        return path if File.file?(path) && File.executable?(path)
      end
    end
    nil
  end

  def self.render(cmd, directory, timeout: PROBE_TIMEOUT_S)
    # Capture both streams without a full stderr pipe blocking the DOM on stdout.
    out = File.join(directory, "stdout")
    err = File.join(directory, "stderr")
    pid = Process.spawn(*cmd, out: out, err: err, pgroup: true)
    begin
      status = Timeout.timeout(timeout) { Process.wait2(pid).last }
    rescue Timeout::Error
      raise GateError, "shell_gate: the browser did not return within #{timeout}s\n  command: #{cmd.join(' ')}"
    ensure
      unless status
        begin
          Process.kill("KILL", -pid)
          Process.wait(pid)
        rescue Errno::ESRCH, Errno::ECHILD
          # The browser may have exited at the timeout boundary.
        end
      end
    end
    [File.read(out, encoding: "UTF-8"), File.read(err, encoding: "UTF-8").scrub, status.exitstatus]
  end

  def self.run_probe(tgt_src, browser, verbose, runner: method(:render))
    raise GateError, "shell_gate: the mockup has no </body> — cannot inject the probe" unless tgt_src.include?("</body>")

    Dir.mktmpdir("shell-gate-") do |dir|
      page = File.join(dir, "pass2d.probe.html")
      injected = PROBE_JS.gsub("__TARGETS__") { "[" + PROBE_TARGETS.map(&:to_json).join(", ") + "]" }
      File.write(page, tgt_src.sub("</body>") { injected }, encoding: "UTF-8")
      cmd = [browser, "--headless", "--disable-gpu", "--no-sandbox",
             "--user-data-dir=#{File.join(dir, 'chrome-profile')}",
             "--virtual-time-budget=#{VIRTUAL_TIME_BUDGET}", "--window-size=#{WINDOW_SIZE}",
             "--dump-dom", "file://#{page}"]
      out, err, status = runner.call(cmd, dir)
      encoded = out[%r{data-probe="([A-Za-z0-9+/=]*)"}, 1]
      unless encoded
        error = out[/data-probe-error="([^"]*)"/, 1]
        reason = error ? "  probe error : #{CGI.unescapeHTML(error)}\n" : ""
        tail = err.strip.lines.last || "(empty)"
        raise GateError, "shell_gate: the render probe produced no payload — it never executed.\n" \
                         "  browser exit: #{status}\n#{reason}  stderr tail : #{tail}"
      end
      payload = JSON.parse(encoded.unpack1("m0"))
      raise GateError, "shell_gate: invalid render probe payload" unless payload.is_a?(Hash)

      puts "    probe stage: #{payload['stage']}   (#{cmd[1, 5].join(' ')})" if verbose
      payload
    end
  rescue ArgumentError, JSON::ParserError => e
    raise GateError, "shell_gate: invalid render probe payload: #{e.message}"
  end

  def self.check_probe_targets(rep, payload)
    missing = PROBE_TARGETS.reject { |key| payload.dig("targets", key) }
    note = if missing.empty?
             "both .tools buttons present"
           else
             "MISSING: " + missing.map { |key| ".tools button[data-s=\"#{key}\"]" }.join(", ")
           end
    detail = missing.map do |key|
      "    .tools button[data-s=\"#{key}\"] does not exist — the probe has nothing to click.\n" \
      "    Checks 7 and 8 are reported UNMEASURED below rather than as render failures: the fault\n" \
      "    is a missing button, not a dead pill or a dead morph."
    end
    rep.add(nil, "switcher target exists (probe precondition)", missing.empty?, note, detail)
    missing.empty?
  end

  def self.unmeasured(rep, number, name, payload)
    rep.add(number, name, false, "UNMEASURED — the probe stopped at '#{payload['stage']}'",
            ["    Not a render verdict. Fix the failure reported above and re-run."])
  end

  def self.check_7_nav_pill(rep, payload, measured)
    name = "nav pill renders and tracks"
    return unmeasured(rep, 7, name, payload) unless measured

    pill = payload.fetch("pill", {})
    fails = []
    if pill["defaultAtLoad"]
      fails << "    #s-nav IS the default screen — check 7 cannot discriminate in this " \
               "configuration.\n    The escape it exists to catch only happens when it is not."
    end
    fails << "    clicking the s-nav switcher button did not put `on` on #s-nav" unless pill["reached"]
    w1, w2, x1, x2, tx = pill.values_at("w1", "w2", "x1", "x2", "targetX")
    # Ruby considers zero truthy. A zero width is the known negative for this check.
    if !w1 || w1.zero?
      fails << "    the pill measured #{w1}px wide after reaching #s-nav by click.\n" \
               "    nbPlace() sizes it from offsetWidth; a hidden element measures zero, so a\n" \
               "    zero here means nothing re-measured it on the switch."
    else
      if x1 && x2 && x1 == x2
        fails << "    the pill did NOT track: it sat at x=#{x1}px before and after the second tab\n" \
                 "    click. A pill frozen at a plausible offset is what this assertion exists for."
      end
      if tx && x2 && (x2 - tx).abs > 1.0
        fails << "    the pill moved to x=#{x2}px but the tab it was sent to is at x=#{tx}px"
      end
    end
    fails << "    the pill measured #{w2}px wide after the second tab click" if !w2 || w2.zero?
    rep.add(7, name, fails.empty?,
            "default-at-load=#{pill['defaultAtLoad'].to_s.capitalize} reached=#{pill['reached'].to_s.capitalize} " \
            "width=#{w1}px→#{w2}px  x=#{x1}→#{x2} (target #{tx}, #{pill['tabCount']} tabs)", fails)
  end

  def self.check_8_fab_morph(rep, payload, measured)
    name = "FAB morph fires"
    return unmeasured(rep, 8, name, payload) unless measured

    fab = payload.fetch("fab", {})
    before, after = fab.values_at("before", "after")
    unless [before, after].all? { |state| state.is_a?(Hash) && %w[radius bg rest alt].all? { |key| state.key?(key) } }
      rep.add(8, name, false, "the probe never sampled the FAB (stage '#{payload['stage']}')")
      return
    end
    fails = []
    fails << "    clicking the s-list switcher button did not put `on` on #s-list" unless fab["reached"]
    if before["radius"] == after["radius"]
      fails << "    radius did not change: #{before['radius']} before, #{after['radius']} after.\n" \
               "    The morph is a squircle opening into a circle; an unchanged radius is no morph."
    end
    if before["bg"] != after["bg"]
      fails << "    the fill CHANGED: #{before['bg']} → #{after['bg']}. The morph is shape and glyph only;\n" \
               "    the fill stays `--max`. A colour change here is the retracted `--rust` fill\n" \
               "    coming back — see §26 \"FAB in selection mode\"."
    end
    max = hex_to_rgb_css(payload.dig("tokens", "max").to_s)
    if max && after["bg"] != max
      fails << "    the morphed fill is #{after['bg']}, but --max resolves to #{max}.\n" \
               "    The FAB keeps its ordinary treatment through the morph, from the token."
    end
    if before["rest"] == "none" || after["rest"] != "none"
      fails << "    the resting glyph did not go hidden: display #{before['rest']} → #{after['rest']}"
    end
    if before["alt"] != "none" || after["alt"] == "none"
      fails << "    the morphed glyph did not go visible: display #{before['alt']} → #{after['alt']}"
    end
    rep.add(8, name, fails.empty?,
            "radius #{before['radius']}→#{after['radius']}  fill #{before['bg']} (unchanged, --max)  " \
            "glyphs rest #{before['rest']}→#{after['rest']} / morphed #{before['alt']}→#{after['alt']}", fails)
  end

  def self.check_9_token_parity(rep, tgt_src, root)
    name = "token parity with AppColors.kt"
    # Historical mockups are compared against the current app palette too.
    dark, light = extract_kt_color_constants(read_target(root, nil, APP_COLORS))
    if dark.empty? || light.empty?
      rep.add(9, name, false,
              "parsed #{dark.size} DARK_* and #{light.size} LIGHT_* constants from " \
              "#{APP_COLORS} — expected both non-empty; the regex or the file moved")
      return
    end

    fails = []
    excused = []
    checked = 0
    [["dark", ":root", dark], ["light", "body.light", light]].each do |theme, selector, constants|
      extract_hex_props(css_block(tgt_src, selector).to_s).sort.each do |token, hex|
        reason = TOKEN_PARITY_EXCEPTIONS[[token, hex]]
        if reason
          excused << "    (excused) #{theme} #{token}:##{hex} — #{reason}"
          next
        end
        checked += 1
        next if constants.key?(hex)

        fails << "    #{theme} #{token}:##{hex} matches no AppColors.kt #{theme.upcase}_* constant " \
                 "— either it drifted (see B19), or it is an excused token whose VALUE moved (the " \
                 "exception is keyed by (name, value), so a new value is a new claim), or it is a " \
                 "new exception this check does not know about yet"
      end
    end
    note = "#{checked} opaque token(s) checked against #{dark.size}/#{light.size} " \
           "dark/light constants, #{TOKEN_PARITY_EXCEPTIONS.size} named exception(s)"
    note += fails.empty? ? ", all resolve" : ", #{fails.size} unresolved"
    rep.add(9, name, fails.empty?, note, fails + excused)
  rescue SystemCallError => e
    rep.add(9, name, false, "could not read #{APP_COLORS}: #{e.message}")
  end

  def self.check_render(rep, target, browser, verbose)
    if browser
      payload = run_probe(target, browser, verbose)
      measured = check_probe_targets(rep, payload) && payload["stage"] == "complete"
    else
      rep.add(nil, "headless browser available", false, "none of #{CHROME_CANDIDATES.join(', ')} is on PATH",
              ["    Checks 7 and 8 cannot run, so they cannot be green. Install Chromium or run this",
               "    gate where one exists — do not read the absence as a pass."])
      payload = { "stage" => "no-browser" }
      measured = false
    end
    check_7_nav_pill(rep, payload, measured)
    check_8_fab_morph(rep, payload, measured)
  end

  def self.print_report(rep, base, target, browser)
    puts "==== shell gate — #{MOCKUP} ===="
    puts "base   #{base}   target   #{target || 'working tree'}"
    puts "render #{browser} @ #{WINDOW_SIZE}" if browser
    puts
    rep.rows.each do |num, name, ok, note, detail|
      puts "  [#{ok ? 'PASS' : 'FAIL'}] #{num || '·'}  #{name}"
      puts "           #{note}" unless note.to_s.empty?
      puts detail
    end
    bad = rep.rows.count { |_, _, ok, _, _| !ok }
    puts "\n  #{rep.rows.size - bad} passed, #{bad} failed"
    return unless rep.failed

    puts
    puts "  For UNMEASURED results, check the render preconditions first."
    puts "  For checks 1 and 3, verify BASE and the exact declared token changes."
    puts "  For check 9, compare each unresolved colour with its theme and the named exceptions."
  end

  def self.options(argv)
    args = argv.dup
    options = { base: BASE, target: nil, verbose: false, allowed: nil }
    parser = OptionParser.new do |opts|
      opts.banner = "Usage: ruby shell_gate.rb [--base REF] [--target REF] [-v] [--allow-root-change TOKEN ...]"
      opts.on("--base REF", "Baseline ref for checks 1 and 3 (default #{BASE})") { |ref| options[:base] = ref }
      opts.on("--target REF", "Git ref to inspect (default working tree)") { |ref| options[:target] = ref }
      opts.on("-v", "--verbose", "Print the evidence table even on success") { options[:verbose] = true }
      opts.on("--allow-root-change TOKEN", "Exact list of changed token names without leading dashes") do |first|
        raise OptionParser::MissingArgument, "--allow-root-change" if first.start_with?("-")

        names = [first]
        names << args.shift while args.first && !args.first.start_with?("-")
        options[:allowed] = names.map { |name| "--#{name}" }
      end
      opts.on("-h", "--help") { options[:help] = opts.to_s }
    end
    parser.parse!(args)
    raise OptionParser::InvalidArgument, args.join(" ") unless args.empty?

    options
  end

  def self.main(argv = ARGV)
    opts = options(argv)
    if opts[:help]
      puts opts[:help]
      return 0
    end
    root = repo_root
    ref = opts[:target]
    base = read_blob(root, opts[:base], MOCKUP)
    target = read_target(root, ref, MOCKUP)
    diff = git(root, "diff", opts[:base], *Array(ref), "--", MOCKUP)
    rep = Report.new
    check_1_root_identical(rep, base, target, opts[:allowed])
    check_2_vars_defined(rep, target)
    check_3_no_new_hex(rep, diff, opts[:allowed])
    check_4_tags_balanced(rep, target)
    check_5_switcher_complete(rep, target)
    check_6_one_default_screen(rep, target)
    browser = find_browser
    check_render(rep, target, browser, opts[:verbose])
    check_9_token_parity(rep, target, root)
    check_10_nav_variant_consistent(rep, target)
    print_report(rep, opts[:base], ref, browser) if rep.failed || opts[:verbose]
    rep.failed ? 1 : 0
  rescue OptionParser::ParseError => e
    warn "shell_gate: #{e.message}"
    2
  rescue GateError, SystemCallError => e
    warn e.message
    1
  end
end

exit ShellGate.main if $PROGRAM_NAME == __FILE__
