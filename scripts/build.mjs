// Builds www/ for the Android app from src/index.html (the same page as the web artifact).
import { build } from 'esbuild';
import fs from 'node:fs';
import path from 'node:path';

const version = process.env.NC_VERSION || JSON.parse(fs.readFileSync('package.json', 'utf8')).version;
fs.rmSync('www', { recursive: true, force: true });
fs.mkdirSync('www/fonts/files', { recursive: true });

// fonts bundled so the app looks right offline
const css = [];
const fonts = [['chakra-petch', ['500', '700'], /latin(-ext)?-/], ['zen-kaku-gothic-new', ['400', '500', '700'], null]];
for (const [pkg, weights, only] of fonts) {
  const dir = path.join('node_modules/@fontsource', pkg);
  for (const w of weights) {
    for (const block of fs.readFileSync(path.join(dir, w + '.css'), 'utf8').split('@font-face').slice(1)) {
      const m = block.match(/url\(\.\/files\/([^)]+\.woff2)\)/);
      if (!m || (only && !only.test(m[1]))) continue;
      fs.copyFileSync(path.join(dir, 'files', m[1]), path.join('www/fonts/files', m[1]));
      css.push('@font-face' + block.replace(/, url\([^)]+\.woff\) format\('woff'\)/, ''));
    }
  }
}
fs.writeFileSync('www/fonts/fonts.css', css.join('\n'));

await build({ entryPoints: ['native/native.js'], bundle: true, minify: true, format: 'iife', target: 'es2020', outfile: 'www/native.js', define: {} });
fs.writeFileSync('www/native.js', fs.readFileSync('www/native.js', 'utf8').replace('__NC_VERSION__', version));

let html = fs.readFileSync('src/index.html', 'utf8');
html = html.replace(/<link rel="preconnect"[^>]*>\n?/g, '')
  .replace(/<link href="https:\/\/fonts\.googleapis\.com[^>]*>/, '<link rel="stylesheet" href="fonts/fonts.css">\n<script src="native.js"></script>');
if (!html.includes('native.js')) throw new Error('font link not found');
fs.writeFileSync('www/index.html', html);
fs.cpSync('src/av', 'www/av', { recursive: true });
fs.copyFileSync('src/icon.png', 'www/icon.png');
fs.cpSync('src/sounds', 'www/sounds', { recursive: true });

// one self-contained HTML file for browsers (fonts load from Google Fonts when online)
fs.mkdirSync('dist', { recursive: true });
const uri = (f, t) => 'data:' + t + ';base64,' + fs.readFileSync(f).toString('base64');
let single = fs.readFileSync('src/index.html', 'utf8')
  .replace(/<img src="av\/'\+f\+'\.webp"/, () => '<img src="\'+AVD[f]+\'"')
  .replaceAll('icon.png', () => uri('src/icon.png', 'image/png'))
  // the HTML file streams the sounds from GitHub instead of carrying 4 MB of audio
  .replaceAll("'sounds/", "'https://raw.githubusercontent.com/cabinetdesk/nightcord-pomodoro/main/src/sounds/");
const avd = '{' + fs.readdirSync('src/av').map(f => JSON.stringify(f.replace('.webp', '')) + ':' + JSON.stringify(uri('src/av/' + f, 'image/webp'))).join(',') + '}';
single = single.replace('<script>\n{', () => '<script>\nconst AVD=' + avd + ';\n{');
if (!single.includes("'+AVD[f]+'") || !single.includes('const AVD=')) throw new Error('inlining failed');
single = single.replace('<title>Nightcord Pomodoro</title>', '<title>Nightcord Pomodoro</title>\n<link rel="icon" href="' + uri('src/icon.png', 'image/png') + '">');
fs.writeFileSync('dist/NightcordPomodoro.html', single);
console.log('built www for v' + version, '-', fs.readdirSync('www/fonts/files').length, 'font files');
