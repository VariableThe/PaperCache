import { build } from 'esbuild'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { isBuiltin } from 'node:module'
import { dirname } from 'node:path'

// Keep the server out of the webview. Only the generated file is shipped;
// no node_modules, client libraries, source maps or local configuration.
const output = 'src-tauri/mcp/papercache-mcp.cjs'
const result = await build({
  entryPoints: ['mcp/src/index.ts'],
  outfile: output,
  write: false,
  bundle: true,
  platform: 'node',
  target: 'node22',
  format: 'cjs',
  minify: true,
  legalComments: 'inline',
  metafile: true,
  banner: {
    js: `if (parseInt(process.versions.node, 10) < 22) {
  console.error('PaperCache MCP requires Node.js 22 or newer. Set your client command to its absolute path.')
  process.exit(1)
}`,
  },
})

for (const { path } of result.metafile.outputs[output].imports) {
  if (!isBuiltin(path)) throw new Error('Unbundled MCP dependency: ' + path)
}

// Retain the license of each package that contributes code to this file.
const packages = new Set()
for (const path of Object.keys(result.metafile.outputs[output].inputs)) {
  const dir = path.match(/^(.*node_modules\/(?:@[^/]+\/)?[^/]+)/)?.[1]
  if (dir) packages.add(dir)
}
let code = result.outputFiles[0].text
for (const dir of [...packages].sort()) {
  const { name, version } = JSON.parse(readFileSync(dir + '/package.json', 'utf8'))
  const license = readFileSync(dir + '/LICENSE', 'utf8').replaceAll('*/', '* /')
  code += `\n/*! ${name} ${version}\n${license}\n*/\n`
}

mkdirSync(dirname(output), { recursive: true })
writeFileSync(output, code)
console.log(`Built ${output} (${Buffer.byteLength(code)} bytes)`)
