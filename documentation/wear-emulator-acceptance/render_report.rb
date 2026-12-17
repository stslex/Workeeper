#!/usr/bin/env ruby
# SPDX-License-Identifier: GPL-3.0-only
require "cgi"
require "rexml/document"
require "tempfile"
require_relative "adb_acceptance"

module RenderReport
  extend self
  SCOPE = "Presentation summary of canonical acceptance receipts. This is not raw instrumented " \
          "or Gradle JUnit evidence. Original test output, screenshots and receipts remain authoritative. " \
          "Emulator observations do not establish physical-watch acceptance or real phone transport."

  def text(value)
    value.to_s.gsub(/[\x00-\x08\x0B\x0C\x0E-\x1F\uFFFE\uFFFF]/, "\uFFFD")
  end

  def escaped(value)
    CGI.escapeHTML(text(value))
  end

  def markdown(value)
    escaped(value).lines(chomp: true).join(" ").gsub(/[\\\x60*_{}\[\]()#+.!|>~-]/) { |char| "\\" + char }
  end

  def relative_link(cohort, target)
    AdbAcceptance.require_local_path(cohort, target)
    target.relative_path_from(cohort).to_s.b.gsub(%r{[^a-zA-Z0-9._~/-]}) { |byte| format("%%%02X", byte.ord) }
  end

  def link(cohort, target, label, html: false)
    url = relative_link(cohort, target)
    html ? %(<a href="#{escaped(url)}">#{escaped(label)}</a>) : "[#{markdown(label)}](#{url})"
  end

  def duration(receipt)
    seconds = Time.iso8601(receipt.fetch("finished_at")) - Time.iso8601(receipt.fetch("started_at"))
    format("%.3f", seconds) if seconds >= 0
  rescue KeyError, ArgumentError, TypeError
    nil
  end

  def source_properties(plan)
    source = plan.fetch("source")
    inventory = JSON.generate(source.fetch("files").sort.to_h, ascii_only: true)
    {
      "Cohort" => plan["cohort"], "Source HEAD" => source["head"], "Source branch" => source["branch"],
      "Source inventory paths" => source["files"].size.to_s,
      "Source inventory SHA-256 (compact sorted JSON)" => Digest::SHA256.hexdigest(inventory),
      "Application package" => plan["package"], "Application APK SHA-256" => plan["apk"]["sha256"],
      "Instrumentation package" => plan["test_package"], "Instrumentation APK SHA-256" => plan["test_apk"]["sha256"]
    }
  end

  def invocation_details(receipt)
    detail = receipt.fetch("detail", {})
    invocations = detail.fetch("invocations", [])
    if invocations.empty? && detail["receipt"].is_a?(Hash)
      invocations = [{ "selection" => detail.fetch("fixture", "instrumentation"),
                       "status" => receipt.fetch("status"), "detail" => detail }]
    end
    invocations.map do |invocation|
      payload = invocation.fetch("detail", {})
      captured = payload.fetch("receipt", {})
      selection = invocation.fetch("selection", "unknown").to_s
      fixture = payload.fetch("fixture", captured["fixture"])
      fixture ||= selection.delete_prefix("fixture:") if selection.start_with?("fixture:")
      {
        selection: selection, status: invocation.fetch("status", "BLOCKED"), fixture: fixture || "not retained",
        classification: captured.fetch("sourceClassification", "not retained; inspect raw receipts"),
        reason: invocation.fetch("reason", ""), artifact_directory: payload["artifacts"],
        started_at: invocation["started_at"], finished_at: invocation["finished_at"]
      }
    end
  end

  def cases(cohort, plan, summary)
    plan.fetch("expected").each_with_index.map do |(case_id, expected), index|
      directory = cohort / "cases" / case_id
      receipt_path = directory / "receipt.json"
      recorded = summary["cases"][case_id]
      receipt = recorded ? JSON.parse(receipt_path.read) : {}
      artifacts = receipt.fetch("artifacts", {}).keys.sort.map { |relative| directory / relative }
      artifacts.each { |path| relative_link(cohort, path) }
      {
        id: case_id, anchor: "case-#{index + 1}", kind: expected["kind"],
        status: recorded ? recorded["status"] : "BLOCKED",
        reason: recorded ? recorded["reason"] : "Missing required case receipt; observation not recorded.",
        missing: recorded.nil?, directory: directory, receipt_path: receipt_path, receipt: receipt,
        artifacts: artifacts, invocations: invocation_details(receipt),
        screenshots: artifacts.select { |path| path.extname.downcase == ".png" },
        captured_receipts: artifacts.select { |path| path.basename.to_s == "receipt.json" }
      }
    end
  end

  def evidence_links(cohort, row, html: false)
    paths = row[:missing] ? [] : [row[:receipt_path]]
    paths += row[:artifacts].select do |path|
      name = path.basename.to_s
      path.dirname == row[:directory] && (%w[commands.jsonl observations.jsonl invocations.json].include?(name) ||
                                         name.start_with?("operator-"))
    end
    paths.map { |path| link(cohort, path, path.basename, html: html) }
  end

  def invocation_links(cohort, row, invocation, html: false)
    paths = []
    if invocation[:artifact_directory]
      path = row[:directory] / invocation[:artifact_directory] / "receipt.json"
      paths << [path, "instrumented receipt"] if row[:artifacts].include?(path)
    end
    ledger = row[:directory] / "commands.jsonl"
    if row[:artifacts].include?(ledger)
      paths << [ledger, "timestamped commands/errors"]
      start = invocation[:started_at]
      finish = invocation[:finished_at]
      if start && finish
        ledger.each_line do |line|
          command = JSON.parse(line)
          began = command.fetch("started_at", "")
          ended = command.fetch("finished_at", "")
          next unless start <= began && began <= ended && ended <= finish
          next unless command.fetch("argv", []).any? { |arg| arg.to_s.start_with?("am instrument ") }
          %w[stdout stderr].each do |field|
            file = row[:directory] / command.fetch(field)
            paths << [file, "raw instrumentation #{field}"] if row[:artifacts].include?(file) && file.size.positive?
          end
        end
      end
    end
    paths.map { |path, label| link(cohort, path, label, html: html) }
  end

  def receipt_description(path)
    captured = JSON.parse(path.read)
    "#{captured.fetch('method', 'unknown method')} / #{captured.fetch('fixture', 'unknown fixture')}: " \
      "#{captured.fetch('status', 'unknown')} / #{captured.fetch('sourceClassification', 'not retained')}"
  end

  def counts(rows)
    %w[PASS FAIL BLOCKED].to_h { |status| [status, rows.count { |row| row[:status] == status }] }
  end

  def render_markdown(cohort, summary, plan, rows, generated)
    totals = counts(rows)
    lines = ["# Wear emulator acceptance report", "", "**Result: #{markdown(summary['status'])}**", "",
             markdown(SCOPE), "", "Generated: #{markdown(generated)}", "",
             "Required rows: #{rows.size}; recorded: #{summary['recorded']}; missing: #{summary['missing'].size}.",
             "PASS: #{totals['PASS']}; FAIL: #{totals['FAIL']}; BLOCKED (including missing): #{totals['BLOCKED']}.", "",
             "[HTML screenshot gallery](report.html) · [Summary JUnit XML](report.xml) · " \
             "[Canonical JSON](report.json) · [Plan and full source hashes](plan.json)", "", "## Provenance", ""]
    source_properties(plan).each { |key, value| lines << "- #{markdown(key)}: #{markdown(value)}" }
    lines += ["", "## Required observations", "", "| Case | Status | Reason |", "| --- | --- | --- |"]
    rows.each do |row|
      lines << "| [#{markdown(row[:id])}](report.html##{row[:anchor]}) | #{row[:status]} | #{markdown(row[:reason])} |"
    end
    rows.each do |row|
      lines += ["", "## #{markdown(row[:id])}", "", "**#{row[:status]}** — #{markdown(row[:reason])}", ""]
      links = evidence_links(cohort, row)
      lines << (links.empty? ? "No raw case evidence has been recorded." : links.join(" · "))
      row[:invocations].each do |invocation|
        lines += ["", "- #{markdown(invocation[:selection])}: #{markdown(invocation[:status])}; " \
                      "fixture #{markdown(invocation[:fixture])}; #{markdown(invocation[:classification])}. " \
                      "#{markdown(invocation[:reason])}"]
        lines << "  " + invocation_links(cohort, row, invocation).join(" · ")
      end
      row[:captured_receipts].each { |path| lines << "- " + link(cohort, path, receipt_description(path)) }
      row[:screenshots].each { |path| lines << "- " + link(cohort, path, path.relative_path_from(row[:directory])) }
    end
    lines.join("\n") + "\n"
  end

  def render_html(cohort, summary, plan, rows, generated)
    parts = [<<~HTML.chomp]
      <!doctype html><html lang="en"><meta charset="utf-8">
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <title>Wear emulator acceptance report</title><style>
      body{font:16px/1.5 system-ui,sans-serif;max-width:1200px;margin:2rem auto;padding:0 1rem;color:#20232a}
      a{color:#164f9c}td,th{padding:.5rem;text-align:left;vertical-align:top;border-bottom:1px solid #ddd}
      table{border-collapse:collapse;width:100%}code,pre{white-space:pre-wrap;overflow-wrap:anywhere}
      .PASS{color:#11632c}.FAIL{color:#a51f20}.BLOCKED{color:#805500}
      .gallery{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:1rem}
      figure{margin:0;padding:.75rem;border:1px solid #ddd}img{width:100%;height:280px;object-fit:contain}
      figcaption,dd{overflow-wrap:anywhere}section{margin-top:2.5rem}dt{font-weight:600}
      </style><body><h1>Wear emulator acceptance report</h1>
      <h2 class="#{escaped(summary['status'])}">#{escaped(summary['status'])}</h2>
      <p>#{escaped(SCOPE)}</p><p>Generated: #{escaped(generated)}</p>
      <p>Required: #{rows.size} · Recorded: #{summary['recorded']} · Missing: #{summary['missing'].size}</p>
      <p>#{counts(rows).map { |key, value| "#{key}: #{value}" }.join(' · ')} (missing rows are BLOCKED)</p>
      <p><a href="report.md">Markdown</a> · <a href="report.xml">Summary JUnit XML</a> · <a href="report.json">Canonical JSON</a> · <a href="plan.json">Plan and full source hashes</a></p>
      <h2>Provenance</h2><dl>
    HTML
    source_properties(plan).each { |key, value| parts << "<dt>#{escaped(key)}</dt><dd>#{escaped(value)}</dd>" }
    parts << "</dl><h2>Required observations</h2><table><tr><th>Case</th><th>Status</th><th>Reason</th></tr>"
    rows.each do |row|
      parts << %(<tr><td><a href="##{row[:anchor]}">#{escaped(row[:id])}</a></td>) +
               %(<td class="#{row[:status]}">#{row[:status]}</td><td>#{escaped(row[:reason])}</td></tr>)
    end
    parts << "</table>"
    rows.each do |row|
      parts << %(<section id="#{row[:anchor]}"><h2>#{escaped(row[:id])}</h2>) +
               %(<p class="#{row[:status]}"><strong>#{row[:status]}</strong>: #{escaped(row[:reason])}</p>)
      links = evidence_links(cohort, row, html: true)
      parts << "<p>#{links.empty? ? 'No raw case evidence recorded.' : links.join(' · ')}</p>"
      unless row[:invocations].empty?
        parts << "<table><tr><th>Invocation</th><th>Result</th><th>Fixture/source</th><th>Reason</th></tr>"
        row[:invocations].each do |invocation|
          parts << "<tr><td>#{escaped(invocation[:selection])}</td><td>#{escaped(invocation[:status])}</td>" \
                   "<td>#{escaped(invocation[:fixture])}<br>#{escaped(invocation[:classification])}</td>" \
                   "<td>#{escaped(invocation[:reason])}<br>" +
                   invocation_links(cohort, row, invocation, html: true).join(" · ") + "</td></tr>"
        end
        parts << "</table>"
      end
      unless row[:captured_receipts].empty?
        parts << "<details><summary>Captured instrumentation receipts and classifications</summary><ul>"
        row[:captured_receipts].each do |path|
          parts << "<li>#{link(cohort, path, receipt_description(path), html: true)}</li>"
        end
        parts << "</ul></details>"
      end
      parts << '<div class="gallery">'
      row[:screenshots].each do |path|
        url = escaped(relative_link(cohort, path))
        caption = escaped(path.relative_path_from(row[:directory]))
        parts << %(<figure><a href="#{url}"><img loading="lazy" src="#{url}" alt="#{caption}"></a>) +
                 "<figcaption>#{caption}</figcaption></figure>"
      end
      parts << "</div></section>"
    end
    parts << "</body></html>"
    parts.join("\n") + "\n"
  end

  def render_junit(cohort, plan, rows, generated)
    totals = counts(rows)
    attrs = { "tests" => rows.size.to_s, "failures" => totals["FAIL"].to_s, "errors" => totals["BLOCKED"].to_s,
              "skipped" => "0" }
    document = REXML::Document.new
    document << REXML::XMLDecl.new("1.0", "UTF-8")
    root = document.add_element("testsuites", attrs)
    suite = root.add_element("testsuite", attrs.merge("name" => "Wear emulator acceptance summary", "timestamp" => generated))
    properties = suite.add_element("properties")
    { "Evidence scope" => SCOPE }.merge(source_properties(plan)).each do |key, value|
      properties.add_element("property", "name" => text(key), "value" => text(value))
    end
    rows.each do |row|
      attributes = { "classname" => "wear.emulator.acceptance.summary.#{row[:kind]}", "name" => text(row[:id]) }
      elapsed = duration(row[:receipt])
      attributes["time"] = elapsed if elapsed
      node = suite.add_element("testcase", attributes)
      unless row[:status] == "PASS"
        tag = row[:status] == "FAIL" ? "failure" : "error"
        kind = tag == "failure" ? "ObservedAcceptanceFailure" : "AcceptanceBlockedOrMissing"
        node.add_element(tag, "type" => kind, "message" => text(row[:reason])).text = text(row[:reason])
      end
      output = [SCOPE, "Status: #{row[:status]}", "Reason: #{row[:reason]}", "Human report: report.html##{row[:anchor]}"]
      output << "Raw receipt: #{relative_link(cohort, row[:receipt_path])}" unless row[:missing]
      row[:invocations].each do |invocation|
        output << "#{invocation[:selection]}: #{invocation[:status]}; fixture=#{invocation[:fixture]}; " \
                  "source=#{invocation[:classification]}; #{invocation[:reason]}"
      end
      node.add_element("system-out").text = text(output.join("\n"))
    end
    document.to_s + "\n"
  end

  def write_output(path, content)
    Tempfile.create([path.basename.to_s + ".", ".tmp"], path.dirname.to_s) do |file|
      file.binmode
      file.write(content)
      file.close
      File.rename(file.path, path)
    end
  end

  def main(argv)
    cohort = nil
    options = OptionParser.new do |parser|
      parser.on("--cohort DIR") { |s| cohort = Pathname(s).realpath }
    end
    abort options.to_s unless options.parse(argv).empty? && cohort
    abort "Report output must remain outside the repository" if cohort.ascend.include?(AdbAcceptance::ROOT)
    summary = AdbAcceptance.report(cohort)
    plan = JSON.parse((cohort / "plan.json").read)
    rows = cases(cohort, plan, summary)
    generated = AdbAcceptance.utc
    outputs = {
      "report.md" => render_markdown(cohort, summary, plan, rows, generated),
      "report.html" => render_html(cohort, summary, plan, rows, generated),
      "report.xml" => render_junit(cohort, plan, rows, generated)
    }
    outputs.each { |name, content| write_output(cohort / name, content) }
    puts JSON.pretty_generate("status" => summary["status"], "rows" => rows.size,
                              "outputs" => outputs.keys.map { |name| (cohort / name).to_s })
    { "PASS" => 0, "FAIL" => 1, "BLOCKED" => 2 }.fetch(summary["status"])
  end
end

exit RenderReport.main(ARGV) if $PROGRAM_NAME == __FILE__
