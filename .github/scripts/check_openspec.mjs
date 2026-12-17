import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync, readdirSync, realpathSync, statSync } from 'node:fs'
import { basename, join, relative, resolve, sep } from 'node:path'
import { pathToFileURL } from 'node:url'

const matches = (text, pattern) => [...text.matchAll(pattern)].map(match => match[1])
const read = file => readFileSync(file, 'utf8')
const cli = (...args) => JSON.parse(execFileSync('openspec', [...args, '--json'], { encoding: 'utf8' }))

function compare(label, indexed, expected) {
  const found = new Set(indexed)
  const missing = [...expected].filter(key => !found.has(key))
  const extra = [...found].filter(key => !expected.has(key))
  if (!expected.size || indexed.length !== found.size || missing.length || extra.length) {
    throw Error(`${label} inventory mismatch: ${indexed.length} rows, ${found.size} distinct, ${expected.size} expected. Missing ${missing}, extra ${extra}`)
  }
}

function requireContent(file) {
  const content = read(file)
  if (!content.trim()) throw Error(`Empty archive artifact: ${file}`)
  return content
}

export function checkArchives(root, index, capabilities, archives) {
  const captured = new Set()
  const baselines = new Set()
  for (const { name, totalTasks, completedTasks } of archives) {
    const dir = join(root, 'openspec/changes/archive', name)
    const specs = join(dir, 'specs')
    const ids = new Set()
    if (existsSync(specs)) {
      for (const file of readdirSync(specs, { recursive: true })) {
        if (!file.endsWith('/spec.md')) continue
        requireContent(join(specs, file))
        const id = file.slice(0, -'/spec.md'.length)
        captured.add(id)
        ids.add(id)
      }
    }
    if (!/^\d{4}-\d\d-\d\d-baseline-.+/.test(name)) continue
    baselines.add(name)
    for (const file of ['.openspec.yaml', 'design.md', 'tasks.md']) requireContent(join(dir, file))
    if (!totalTasks || totalTasks !== completedTasks) throw Error(`Incomplete tasks in ${name}`)
    compare(name, matches(requireContent(join(dir, 'proposal.md')), /^- `([^`]+)`:/gm), ids)
  }
  const missing = [...capabilities].filter(id => !captured.has(id))
  if (missing.length) throw Error(`Capabilities without archived specs: ${missing}`)
  compare('Baseline', matches(index, /\]\(changes\/archive\/([^/]+-baseline-[^/]+)\/design\.md\)/g), baselines)
}

function checkSource(root, sources, evidence, where) {
  const match = /^\[([^\]]+)\]\(\.\.\/\.\.\/([^()]+)\) `([^`]+)`$/.exec(evidence)
  if (!match) throw Error(`${where}: Invalid coverage or evidence`)
  const [, label, file, anchor] = match
  const path = resolve(root, file)
  const source = existsSync(path) && realpathSync(path)
  if (!source || relative(root, source).startsWith('..' + sep) || basename(source) !== label || !statSync(source).isFile()) {
    throw Error(`${where}: Invalid evidence path: ${file}`)
  }
  if (!sources.has(source)) sources.set(source, read(source))
  if (!sources.get(source).includes(anchor)) throw Error(`${where}: Missing evidence anchor in ${file}: ${anchor}`)
}

export function checkScenarios(root, inventory) {
  const expected = new Set()
  for (const [id, titles] of inventory) {
    for (const title of titles) {
      const key = `${id}: ${title}`
      if (expected.has(key)) throw Error(`Duplicate scenario title in ${key}`)
      expected.add(key)
    }
  }
  const tables = join(root, 'openspec/verification')
  const rows = []
  const sources = new Map()
  for (const page of readdirSync(tables).sort()) {
    if (!page.endsWith('.md') || page === 'README.md') continue
    let id
    for (const [number, line] of read(join(tables, page)).split(/\r?\n/).entries()) {
      const where = `${page}:${number + 1}`
      if (line.startsWith('## ')) {
        id = /^## \[([^\]]+)\]\(\.\.\/specs\/\1\/spec\.md\)$/.exec(line)?.[1]
        if (!inventory.has(id)) throw Error(`${where}: Invalid capability heading`)
      }
      if (!line.startsWith('|') || line.startsWith('| Scenario | Coverage |') || line.startsWith('| --- | --- |')) continue
      const cells = line.replace(/^\||\|$/g, '').split('|').map(cell => cell.trim())
      if (!id || cells.length !== 4 || cells.includes('')) throw Error(`${where}: Expected four nonempty cells`)
      const [title, status, evidence] = cells
      rows.push(`${id}: ${title}`)
      if (status === 'Gap' && evidence === '—') continue
      if (!['Automated', 'Partial'].includes(status)) throw Error(`${where}: Invalid coverage for ${title}`)
      checkSource(root, sources, evidence, where)
    }
  }
  compare('Scenario', rows, expected)
  return rows.length
}

function check() {
  const root = process.cwd()
  const report = cli('doctor')
  if (!report.root.healthy || resolve(report.root.path) !== root) throw Error(JSON.stringify(report))
  const index = read('openspec/coverage.md')
  const capabilities = new Set(cli('list', '--specs').specs.map(s => s.id))
  compare('Capability', matches(index, /\]\(specs\/([^()\s]+)\/spec\.md\)/g), capabilities)
  const modules = new Set(matches(read('settings.gradle.kts'), /^include\("(:[^"]+)"\)/gm))
  compare('Gradle module', matches(index, /^\| `(:[^`]+)` \|/gm), modules)
  const workflows = new Set(readdirSync('.github/workflows').filter(name => /\.ya?ml$/.test(name)))
  compare('Workflow', matches(index, /\]\(\.\.\/\.github\/workflows\/([^()]+)\)/g), workflows)
  checkArchives(root, index, capabilities, cli('list', '--archived').changes)
  const inventory = new Map()
  for (const id of capabilities) {
    const { requirements } = cli('show', id, '--type', 'spec')
    inventory.set(id, requirements.flatMap(r => r.scenarios.map(s => s.name)))
  }
  const scenarios = checkScenarios(root, inventory)
  for (const [, owner, contracts] of index.matchAll(/^\| ([^|\n]+) \| ([^|\n]+) \|$/gm)) {
    const ids = matches(contracts, /`([^`]+)`/g)
    if ((/^(`:|\[)/.test(owner) || ids.length) && (!ids.length || ids.some(id => !capabilities.has(id)))) {
      throw Error(`Invalid contract IDs for ${owner}: ${ids}`)
    }
  }
  for (const file of matches(index, /\]\(([^)#]+)\)/g)) {
    if (!file.startsWith('https://') && !existsSync(join('openspec', file))) throw Error(`Broken coverage link: ${file}`)
  }
  for (const scope of ['--all', '--archived']) {
    execFileSync('openspec', ['validate', scope, '--strict', '--no-interactive'], { stdio: 'inherit' })
  }
  console.log(`Verified ${capabilities.size} capabilities, ${scenarios} scenarios, ${modules.size} modules and ${workflows.size} workflows`)
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) check()
