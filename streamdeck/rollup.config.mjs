import commonjs from '@rollup/plugin-commonjs'
import nodeResolve from '@rollup/plugin-node-resolve'
import terser from '@rollup/plugin-terser'
import typescript from '@rollup/plugin-typescript'

export default {
  input: 'src/plugin.ts',
  output: { file: 'de.leitstelle-live.spiel.sdPlugin/bin/plugin.js', format: 'es' },
  plugins: [
    typescript({ include: ['src/**'], compilerOptions: { noEmit: false, allowImportingTsExtensions: false, rewriteRelativeImportExtensions: true } }),
    nodeResolve({ browser: false, exportConditions: ['node'], preferBuiltins: true }),
    commonjs(),
    terser(),
    {
      name: 'module-package',
      generateBundle() {
        this.emitFile({ type: 'asset', fileName: 'package.json', source: '{ "type": "module" }' })
      },
    },
  ],
}
