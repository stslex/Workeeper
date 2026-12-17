import assert from 'node:assert/strict'
import { mkdirSync, mkdtempSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { test } from 'node:test'
import { checkArchives, checkScenarios } from './check_openspec.mjs'

const heading = '## [history](../specs/history/spec.md)\n'
const row = '| Undo | Automated | [HistoryTest.kt](../../HistoryTest.kt) `undoKeepsHistory` | Row survives. |\n'

function fixture(t) {
  const root = realpathSync(mkdtempSync(join(tmpdir(), 'contracts-')))
  t.after(() => rmSync(root, { force: true, recursive: true }))
  const tables = join(root, 'openspec/verification')
  mkdirSync(tables, { recursive: true })
  const source = join(root, 'HistoryTest.kt')
  writeFileSync(source, 'fun undoKeepsHistory()\n')
  function check(rows, titles = ['Undo']) {
    writeFileSync(join(tables, 'workouts.md'), heading + rows)
    return checkScenarios(root, new Map([['history', titles]]))
  }
  return { root, source, check }
}

test('preserves coverage levels and a scenario named Scenario', t => {
  const { check } = fixture(t)
  assert.equal(check(row), 1)
  assert.equal(check(row.replace('Automated', 'Partial')), 1)
  assert.equal(check('| Undo | Gap | — | Check storage after undo. |'), 1)
  assert.equal(check(row.replace('Undo', 'Scenario'), ['Scenario']), 1)
})

test('rejects a missing row', t => {
  assert.throws(() => fixture(t).check(''), /Missing .*history.*Undo/)
})

test('rejects a duplicate row', t => {
  assert.throws(() => fixture(t).check(row + row), /Scenario inventory mismatch/)
})

test('rejects a missing anchor', t => {
  const { check, source } = fixture(t)
  writeFileSync(source, 'fun anotherTest()\n')
  assert.throws(() => check(row), /Missing evidence anchor/)
})

test('rejects missing evidence and symlinks outside the repository', t => {
  const { check, root } = fixture(t)
  const missing = row.replaceAll('HistoryTest.kt', 'Missing.kt')
  assert.throws(() => check(missing), /Invalid evidence path/)
  symlinkSync(import.meta.filename, join(root, 'Missing.kt'))
  assert.throws(() => check(missing), /Invalid evidence path/)
  for (const status of ['Automated', 'Partial', 'Unknown']) {
    assert.throws(() => check(`| Undo | ${status} | — | Only a claim. |`), /Invalid coverage/)
  }
})

test('rejects retired scenarios, repeated titles and empty inventories', t => {
  const { check } = fixture(t)
  assert.throws(() => check(row + row.replace('Undo', 'Former')), /extra .*Former/)
  assert.throws(() => check(row, ['Undo', 'Undo']), /Duplicate scenario title/)
  assert.throws(() => check('', []), /Scenario inventory mismatch/)
})

test('only CLI-discoverable archives can supply a capability', t => {
  const { root } = fixture(t)
  const name = '2026-01-01-baseline-history'
  const dir = join(root, 'openspec/changes/archive', name)
  const index = `[history](changes/archive/${name}/design.md)`
  mkdirSync(join(dir, 'specs/history'), { recursive: true })
  for (const file of ['.openspec.yaml', 'tasks.md', 'design.md', 'specs/history/spec.md']) {
    writeFileSync(join(dir, file), 'fixture')
  }
  writeFileSync(join(dir, 'proposal.md'), '- `history`: captured')
  const entries = [{ name, totalTasks: 1, completedTasks: 1 }]
  assert.throws(() => checkArchives(root, index, ['history'], []), /without archived specs.*history/)
  checkArchives(root, index, ['history'], entries)
  assert.throws(() => checkArchives(root, index, ['history', 'library'], entries), /without archived specs.*library/)
})
