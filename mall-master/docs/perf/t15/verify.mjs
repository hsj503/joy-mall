import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import { cases, chart } from './display.mjs'
import { compare, loadSets, readJson } from './sets.mjs'

const paths = process.argv.slice(2)
const render = paths.length === 1 && paths[0] === '--render'
const archived = render || paths.length === 0
if (!archived && paths.length !== 2) {
  console.error('Usage: node verify.mjs [--render | before.json after.json]')
  process.exit(2)
}
const [before, after] = (!archived ? paths : ['before', 'after'].map(phase =>
  new URL('../raw/t15/' + phase + '.json', import.meta.url))).map(readJson)
const sets = loadSets()
const report = compare(before, after, sets)
if (archived) {
  const files = { 'cases.md': cases(sets, before, after), 'results.svg': chart(report) }
  for (const [name, contents] of Object.entries(files)) {
    const url = new URL(name, import.meta.url)
    if (render) writeFileSync(url, contents)
    else assert.equal(readFileSync(url, 'utf8').replaceAll('\r\n', '\n'), contents, 'Stale ' + name)
  }
}
console.log(JSON.stringify(report, null, 2))
