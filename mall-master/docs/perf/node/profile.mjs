import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

// Use the original JSON for timing. Never copy JVM arguments or stack traces into the report.
const [directory, recording, output] = process.argv.slice(2)
if (!directory || !recording || !output || !process.env.JAVA_HOME) {
  throw Error('Set JAVA_HOME to JDK 17. Usage: node profile.mjs result-dir recording.jfr new.tsv')
}
const windows = fs
  .readdirSync(directory)
  .filter((file) => file.endsWith('-c1000.json'))
  .sort()
  .map((file) => {
    const { id, n, unique } = JSON.parse(fs.readFileSync(path.join(directory, file)))
    assert.equal(n, 1000)
    assert.ok(Number.isSafeInteger(id) && Number.isSafeInteger(unique.startedAtMs))
    assert.ok(unique.summary.elapsedMs > 0)
    return [id, unique.startedAtMs, unique.summary.elapsedMs].join(':')
  })
assert.ok(windows.length > 0)
const java = path.join(
  process.env.JAVA_HOME,
  'bin',
  process.platform === 'win32' ? 'java.exe' : 'java',
)
const source = fileURLToPath(new URL('./WaitProfile.java', import.meta.url))
const tsv = execFileSync(java, [source, recording, ...windows], { encoding: 'utf8' }).replaceAll(
  '\r\n',
  '\n',
)
for (const window of windows) {
  const activity = window.split(':')[0]
  assert.ok(tsv.includes('\n' + activity + '\t'), 'Missing JFR events for activity ' + activity)
}
fs.writeFileSync(output, tsv, { flag: 'wx' })
