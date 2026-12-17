# frozen_string_literal: true

require_relative "ios_test_support"
require "ios_replacement_crashes"

class TrialEvidenceTest < IosEvidenceTest
  Runner = IosReplacementCrashes

  def test_nested_plan_preserves_other_targets_and_existing_environment
    root = scratch
    input = root / "example.xctestrun"
    input.write(<<~XML)
      <plist version="1.0"><dict><key>TestConfigurations</key><array><dict>
      <key>TestTargets</key><array>
      <dict><key>BlueprintName</key><string>WorkeeperTests</string></dict>
      <dict><key>BlueprintName</key><string>WorkeeperUITests</string>
      <key>EnvironmentVariables</key><dict><key>OLD</key><string>preserve</string></dict></dict>
      </array></dict></array></dict></plist>
    XML
    path = IosTestPlan.configure(input, "generated", "PHASE_NINE_POINT" => "Committed")
    host, ui = IosTestPlan.read(path).get_elements("array/dict/array/dict")
    assert_equal ["BlueprintName"], IosTestPlan.entries(host).keys
    env = IosTestPlan.entries(IosTestPlan.entries(ui).fetch("EnvironmentVariables"))
    assert_equal({ "OLD" => "preserve", "PHASE_NINE_POINT" => "Committed" }, env.transform_values(&:text))
    refute_includes input.read, "PHASE_NINE_POINT"
  end

  class TrialFixture
    attr_reader :root, :raw, :sample, :record, :deployment, :before, :live, :checkpoints, :admissions

    def uid(number)
      format("00000000-0000-0000-0000-%012x", number)
    end

    def initialize(test, point)
      @test = test
      @point = point
      @root = test.scratch
      @data = @root / "data"
      @raw = @data / "Library/Caches/PhaseNine"
      @raw.mkpath
      @plan = test.plan_for(@root)
      @admissions = []
      @checkpoints = {}
      @receipt = 19
      write_launch(0)
      if point == "Warm"
        @before = event(0, "Serving", "B")
        write("Serving", @before.merge("receipt" => uid(90)))
        write("LeaseTimedOut", event(0, "LeaseTimedOut", "2", owner: uid(3)))
        write("SuccessorAdmitted", event(0, "SuccessorAdmitted", "2/3"))
        @rows = test.rows(["B"], "nonce")
      else
        phase, _, recovered = IosEvidenceTest::PHASES.fetch(point)
        @before = event(0, point, phase)
        write(point, @before)
        @rows = test.rows(recovered == "A" ? ["P"] : ["A", "Late A"], "nonce")
        write_recovery(recovered)
      end
      @live = test.rows(point == "Prepared" ? ["A", "Late A"] : ["B"], "nonce")
      @sample = @root / "barrier.json"
      @sample.write(JSON.generate("barrier" => @before, "live_rows" => @live))
      @deployment = @root / "deployment.json"
      @record = {
        "point" => point, "case_nonce" => uid(5), "nonce" => "nonce", "source_tree" => "tree",
        "udid" => "device", "bundle" => Runner::BUNDLE, "relaunches" => @checkpoints
      }
      @deployment.write(JSON.generate(@record))
    end

    def write_recovery(recovered)
      active = recovered == "A" ? uid(2) : uid(1)
      IosEvidenceTest::CHECKPOINTS.each_key.with_index(1) do |stage, index|
        write_launch(index)
        admission = event(index, "Admitted", recovered, prior_undo: active)
        @admissions << admission
        path = write("#{admission.fetch('launch')}-Admitted", admission)
        @checkpoints[stage] = {
          "launch" => admission.fetch("launch"), "pid" => admission.fetch("pid"),
          "admission_sha256" => Digest::SHA256.file(path.to_s).hexdigest
        }
      end
      terminal = recovered == "A" ? "RestoreFailed" : "RestoreSucceeded"
      delivered = event(1, "Delivered", terminal, owner: recovered == "A" ? uid(4) : uid(1), prior_undo: active)
      launch = delivered.fetch("launch")
      write("#{launch}-Delivered", delivered)
      return if @point == "Delivered"

      write("#{launch}-Finalized", delivered.merge("barrier" => "Finalized", "receipt" => uid(91)))
    end

    def event(index, barrier, phase, owner: uid(1), prior_undo: uid(2))
      @receipt += 1
      {
        "launch" => uid(10 + index), "pid" => 100 + index, "barrier" => barrier, "phase" => phase,
        "receipt" => uid(@receipt), "owner" => owner, "prior_undo" => prior_undo, "source_tree" => "tree",
        "nonce" => "nonce", "case_nonce" => uid(5), "udid" => "device", "bundle" => Runner::BUNDLE
      }
    end

    def write(name, fixture)
      path = @raw / "#{name}.json"
      path.write(JSON.generate(fixture))
      path
    end

    def write_launch(index)
      launch = event(index, "Launch", index.zero? ? "Fixture" : "Normal", owner: "", prior_undo: "")
      write("#{launch.fetch('launch')}-Launch", launch)
    end

    def run
      identity = @point == "Warm" ? Runner::WARM_TEST : Runner::TEST
      views = ->(_result, _dir) { @test.evidence("device", [identity]) }
      measured = [@data, @before, @live, @admissions]
      @test.substitute(
        Runner, uuid: -> { uid(5) },
        wait_for_destination: ->(_udid, _plan, _dir, _deadline) {},
        start_xcodebuild: ->(_args, _log) { IosEvidenceTest::XcodeProcess.new(0) },
        coordinate: ->(*) { measured }, row_sets: ->(_path, _nonce) { @rows }
      ) do
        Runner.trial("device", @root, @plan, @root, "nonce", "tree", @point, views)
      end
    end
  end

  def fixture(point)
    TrialFixture.new(self, point)
  end

  def test_all_scenarios_accept_sql_tuples_and_warm_receipt_rotation
    ["Warm", *PHASES.keys].each do |point|
      trial = fixture(point)
      result = trial.run
      if point == "Warm"
        assert_equal trial.before.merge("receipt" => trial.uid(90)), result.fetch("barrier")
      else
        assert_equal trial.before, result.fetch("barrier"), point
        CHECKPOINTS.values.zip(trial.admissions).each do |role, admission|
          assert_equal admission.fetch("launch"), result.fetch(role).fetch("launch"), "#{point} #{role}"
          assert_equal admission.fetch("pid"), result.fetch(role).fetch("pid"), "#{point} #{role}"
        end
        assert_equal trial.admissions.last, result.fetch("post_write"), point
      end
    end
  end

  def test_warm_rejects_wrong_serving_phase_even_when_both_samples_agree
    trial = fixture("Warm")
    trial.before["phase"] = "A"
    trial.write("Serving", trial.before)
    trial.sample.write(JSON.generate("barrier" => trial.before, "live_rows" => trial.live))
    rejects(/wrong warm serving barrier/) { trial.run }
  end

  def test_warm_rejects_changed_launch_with_unchanged_pid
    trial = fixture("Warm")
    trial.write("Serving", trial.before.merge("launch" => trial.uid(99)))
    rejects(/barrier receipt differs/) { trial.run }
  end

  def test_warm_rotation_requires_a_valid_final_receipt
    [nil, "invalid"].each do |receipt|
      trial = fixture("Warm")
      serving = trial.before.dup
      receipt.nil? ? serving.delete("receipt") : serving["receipt"] = receipt
      trial.write("Serving", serving)
      rejects(nil, "receipt #{receipt.inspect}") { trial.run }
    end
    trial = fixture("Warm")
    trial.write("Serving", trial.before)
    assert_equal trial.before, trial.run.fetch("barrier")
  end

  def test_warm_admission_must_belong_to_the_serving_launch
    trial = fixture("Warm")
    successor = JSON.parse((trial.raw / "SuccessorAdmitted.json").read)
    trial.write("SuccessorAdmitted", successor.merge("launch" => trial.uid(99)))
    rejects(/warm swap lacks admission evidence/) { trial.run }
  end

  def test_prepared_requires_the_original_fixture_barrier
    trial = fixture("Prepared")
    trial.write("Prepared", trial.before.merge("receipt" => trial.uid(99)))
    rejects(/barrier differs from raw fixture receipt/) { trial.run }
  end

  def test_each_barrier_requires_independently_recorded_rows
    ["Warm", *PHASES.keys].each do |point|
      trial = fixture(point)
      trial.sample.write(JSON.generate("barrier" => trial.before, "live_rows" => []))
      rejects(/barrier SQL rows differ/, point) { trial.run }
    end
  end

  def test_each_checkpoint_requires_the_original_admission_bytes
    PHASES.each_key do |point|
      CHECKPOINTS.each_key.with_index do |stage, index|
        trial = fixture(point)
        launch = trial.admissions[index].fetch("launch")
        path = trial.raw / "#{launch}-Admitted.json"
        path.binwrite(path.binread + "\n")
        rejects(/raw admission differs at #{stage}/, "#{point} #{stage}") { trial.run }
      end
    end
  end

  def test_prepared_rejects_mismatched_deployment_pid
    trial = fixture("Prepared")
    trial.checkpoints.fetch("deployed")["pid"] += 1
    trial.deployment.write(JSON.generate(trial.record))
    rejects(/recovery launch differs at deployed/) { trial.run }
  end

  def test_prepared_admission_requires_a_matching_launch
    [["pid", 999], ["launch", 99]].each do |key, replacement|
      trial = fixture("Prepared")
      launch = trial.admissions.first.fetch("launch")
      path = trial.raw / "#{launch}-Launch.json"
      value = key == "launch" ? trial.uid(replacement) : replacement
      path.write(JSON.generate(JSON.parse(path.read).merge(key => value)))
      rejects(/admission differs from launch/, key) { trial.run }
    end
  end

  def test_prepared_rejects_checkpoints_from_another_case
    %w[point nonce case_nonce source_tree bundle udid].each do |key|
      trial = fixture("Prepared")
      trial.deployment.write(JSON.generate(trial.record.merge(key => "another")))
      rejects(/wrong measured deployment/, key) { trial.run }
    end
  end

  def test_missing_evidence_cannot_be_rebuilt_from_the_case
    [
      ["Warm", "barrier.json", /missing barrier sample/],
      ["Prepared", "barrier.json", /missing barrier sample/],
      ["Prepared", "deployment.json", /missing measured deployment/]
    ].each do |point, filename, reason|
      trial = fixture(point)
      (trial.root / filename).unlink
      rejects(reason, "#{point} #{filename}") { trial.run }
    end
    trial = fixture("Prepared")
    trial.checkpoints.delete("post-write")
    trial.deployment.write(JSON.generate(trial.record))
    rejects(/missing ordered relaunch checkpoints/) { trial.run }
  end
end
