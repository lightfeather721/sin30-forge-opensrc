const fs = require('node:fs/promises');
const path = require('node:path');
const sharp = require('sharp');

(async () => {
  const output = path.join(__dirname, '../src/sin30/resources/assets/sin30/icons');
  await fs.mkdir(output, { recursive: true });
  for (const name of ['x', 'chevron-down', 'check', 'search']) {
    const response = await fetch(`https://unpkg.com/lucide-static@0.468.0/icons/${name}.svg`);
    if (!response.ok) throw new Error(`${name}: ${response.status}`);
    const source = (await response.text()).replaceAll('currentColor', '#eef5f0');
    await sharp(Buffer.from(source), { density: 192 }).resize(48, 48).png()
      .toFile(path.join(output, `${name}.png`));
  }
  await fs.copyFile(path.join(__dirname, '../native/loader/assets/LUCIDE-LICENSE.txt'),
    path.join(output, 'LUCIDE-LICENSE.txt'));
})();
