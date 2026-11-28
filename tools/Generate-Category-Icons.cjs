// node tools/Generate-Category-Icons.cjs (requires sharp).
// Original 24-unit icon masters; white coverage is tinted by ClickGUI at draw time.
const fs = require('node:fs/promises');
const path = require('node:path');
const sharp = require('sharp');

const icons = {
  combat: '<path d="M4 3l5 1 10 13-2 2L4 6zM15 4l5-1-1 5-5 6M5 15l4 4M3 21l4-4M15 15l6 6"/>',
  movement: '<path d="M5 4l8 8-8 8M12 4l8 8-8 8M2 9h3M2 15h3"/>',
  player: '<path d="M12 2l8 3v6c0 5-4 9-8 11-4-2-8-6-8-11V5zM8 16c0-4 8-4 8 0"/><circle cx="12" cy="9" r="2.3"/>',
  render: '<path d="M12 2l10 10-10 10L2 12zM7 12l5-5 5 5-5 5zM12 2v5M17 12h5M12 17v5M2 12h5"/>',
  misc: '<path d="M5 3v7m0 5v6M12 3v2m0 5v11M19 3v11m0 5v2M2.5 10h5v5h-5zM9.5 5h5v5h-5zM16.5 14h5v5h-5z"/>',
  ghost: '<path d="M4 21V10a8 8 0 0116 0v11l-4-3-4 3-4-3z"/><path d="M8.5 10v2M15.5 10v2"/>',
  world: '<path d="M12 2l9 5v10l-9 5-9-5V7zM3 7l9 5 9-5M12 12v10M7.5 4.5l9 5"/>',
};
const svg = body => `<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">${body}</svg>`;

(async () => {
  const output = path.join(__dirname, '../src/sin30/resources/assets/sin30/icons/categories');
  const review = path.join(__dirname, '../build/verification');
  await fs.mkdir(output, { recursive: true });
  await fs.mkdir(review, { recursive: true });
  const cells = [];
  for (const [name, body] of Object.entries(icons)) {
    await fs.writeFile(path.join(output, `${name}.svg`), svg(body));
    await sharp(Buffer.from(svg(body)), { density: 384 }).resize(64, 64).png().toFile(path.join(output, `${name}.png`));
    cells.push(`<div class="item"><div class="samples"><span>${svg(body)}</span><span class="active">${svg(body)}</span></div><b>${name}</b></div>`);
  }
  await fs.writeFile(path.join(review, 'category-icons.html'), `<!doctype html><meta charset="utf-8"><title>sin30 category icons</title><style>body{margin:0;background:#151515;color:#ddd;font:14px system-ui;display:flex;gap:24px;padding:40px}.item{width:112px;text-align:center}.samples{display:flex;justify-content:center;gap:24px;margin-bottom:20px}.samples span{color:#9a9a9a}.samples .active{color:#ff615a}svg{width:24px;height:24px;stroke:currentColor}b{text-transform:capitalize;font-weight:500}</style>${cells.join('')}`);
  const previews = Object.values(icons).map((body, index) => ({ input: Buffer.from(svg(body)), left: index * 96 + 32, top: 20 }));
  await sharp({ create: { width: 672, height: 64, channels: 4, background: '#1c1c1c' } }).composite(previews).png().toFile(path.join(review, 'category-icons.png'));
})();
