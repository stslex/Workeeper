# frozen_string_literal: true

# CI needs pinned strings before Gradle resolves its own plugins. Reject ambiguous assignments.
module VersionCatalog
  def self.read(file, *keys)
    parse(File.read(file), *keys)
  end

  def self.parse(catalog, *keys)
    tables = catalog.split(/(?=^[ \t]*\[)/).select { |s| s.match?(/\A[ \t]*\[versions\]\s*(?:#.*)?$/) }
    raise ArgumentError, "expected one versions table in catalog" unless tables.size == 1
    keys.map do |key|
      pattern = /^\s*(["']?)#{Regexp.escape(key)}\1\s*=\s*/
      lines = tables.first.lines.grep(pattern)
      literal = lines.first.to_s.chomp.sub(pattern, "")
      value = literal[/\A(["'])([A-Za-z0-9][A-Za-z0-9.+-]*)\1\s*(?:#.*)?\z/, 2]
      raise ArgumentError, "expected one pinned #{key} in catalog" unless lines.size == 1 && value
      value
    end
  end
end
