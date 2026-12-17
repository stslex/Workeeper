# frozen_string_literal: true

require "rexml/document"
require_relative "ios_app_results"

module IosTestPlan
  extend IosCommands
  extend self

  def read(path)
    bytes = path.binread
    xml = bytes.start_with?("bplist") ? command("plutil", "-convert", "xml1", "-o", "-", path) : bytes
    REXML::Document.new(xml).elements["plist/dict"] || raise("expected a property list dictionary")
  end

  def entries(dict)
    dict.elements.to_a.each_slice(2).to_h { |key, value| [key.text, value] }
  end

  def executable(product, bundle)
    info = entries(read(product / "Info.plist"))
    raise ArgumentError, "wrong build product" unless info.fetch("CFBundleIdentifier").text == bundle
    product / info.fetch("CFBundleExecutable").text
  end

  def only(items)
    raise ArgumentError, "expected exactly one entry, found #{items.size}" unless items.size == 1
    items.first
  end

  def configure(plan, name, environment)
    root = read(plan)
    dict = entries(root)
    targets = if dict.key?("TestConfigurations")
                dict["TestConfigurations"].get_elements("dict").flat_map do |cfg|
                  entries(cfg).fetch("TestTargets").get_elements("dict")
                end
              else
                dict.values.select { |node| node.name == "dict" }
              end
    ui = only(targets.select do |item|
      target = entries(item)
      item == dict["WorkeeperUITests"] || target["BlueprintName"]&.text == "WorkeeperUITests" ||
        target["IsUITestBundle"]&.name == "true"
    end)
    env = entries(ui)["EnvironmentVariables"]
    unless env
      ui.add_element("key").text = "EnvironmentVariables"
      env = ui.add_element("dict")
    end
    environment.each do |key, value|
      node = entries(env)[key]
      unless node
        env.add_element("key").text = key
        node = env.add_element("string")
      end
      node.text = value
    end
    specific = plan.dirname / "#{name}.xctestrun"
    specific.open("wx") { |file| root.document.write(file) }
    specific
  end
end
