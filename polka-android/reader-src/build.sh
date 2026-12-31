set -e
rm -rf dist && mkdir dist && cp src/reader.html src/reader.css dist/
npx esbuild src/reader.js --bundle --splitting --format=esm --outdir=dist --minify --target=chrome100 --alias:fs=./shim/empty.js --alias:yauzl=./shim/empty.js --alias:stream=stream-browserify --alias:path=path-browserify --alias:events=events --alias:buffer=buffer/ --define:global=globalThis --define:process.env.NODE_ENV='"production"' --inject:./shim/proc.js --log-level=warning
npx esbuild src/djvu-worker.js --bundle --format=esm --outfile=dist/djvu-worker.js --minify --target=chrome100 --log-level=warning
cp node_modules/pdfjs-dist/legacy/build/pdf.worker.min.mjs dist/pdf.worker.mjs
cp -r node_modules/pdfjs-dist/cmaps dist/cmaps; cp -r node_modules/pdfjs-dist/standard_fonts dist/fonts
for v in scalar simd128; do mkdir -p dist/$v; cp node_modules/djvu-rs/$v/djvu_rs_bg.wasm dist/$v/; done
