// Single source of the Giro Certo icon family.
// Writes the Android vectors, the editable SVGs in design/icons and design/guia-visual.html.
// Usage: node scripts/generate-icons.mjs
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const drawable = join(root, 'app/src/main/res/drawable');
const svgDir = join(root, 'design/icons');
mkdirSync(svgDir, { recursive: true });

const circle = (x, y, r) => `M${x - r} ${y} a${r} ${r} 0 1 0 ${2 * r} 0 a${r} ${r} 0 1 0 ${-2 * r} 0 Z`;
const rect = (x, y, w, h, r) =>
  `M${x + r} ${y} H${x + w - r} A${r} ${r} 0 0 1 ${x + w} ${y + r} V${y + h - r} A${r} ${r} 0 0 1 ${x + w - r} ${y + h} H${x + r} A${r} ${r} 0 0 1 ${x} ${y + h - r} V${y + r} A${r} ${r} 0 0 1 ${x + r} ${y} Z`;
const dot = (x, y) => `M${x} ${y} h0.01`;

// 24 x 24 grid, 2 px line, round caps and joins, no fill. Names describe the meaning in the app.
const icons = {
  home: ['Início', 'M4 11 L12 4 L20 11 M6 9.5 V20 H18 V9.5 M10 20 V15 H14 V20'],
  copilot: ['Copiloto', `${rect(7, 3, 10, 18, 4)} ${circle(12, 7.5, 0.6)} ${circle(12, 12, 0.6)} ${circle(12, 16.5, 0.6)}`],
  diary: ['Ganhos', 'M17 8 V6 A2 2 0 0 0 15 4 H6 A2 2 0 0 0 4 6 V18 A2 2 0 0 0 6 20 H18 A2 2 0 0 0 20 18 V10 A2 2 0 0 0 18 8 H6 A2 2 0 0 1 4 6 M16 14 h0.01'],
  goals: ['Metas', 'M6 21 V4 H18 L15 8.5 L18 13 H6'],
  history: ['Histórico', 'M4.5 9 A8 8 0 1 1 4 12 M4 4.5 V9 H8.5 M12 8 V12.5 L15 14'],
  profile: ['Perfil', `${circle(12, 8, 4)} M4.5 20 A7.5 7.5 0 0 1 19.5 20`],
  settings: ['Ajustes', `M4 7 H13 M17 7 H20 M4 17 H7 M11 17 H20 ${circle(15, 7, 2)} ${circle(9, 17, 2)}`],
  advanced: ['Diagnóstico', 'M3 12 H7 L10 5 L14 19 L17 12 H21'],
  voice: ['Voz', `${rect(9, 3, 6, 11, 3)} M5.5 11 A6.5 6.5 0 0 0 18.5 11 M12 17.5 V21`],
  bell: ['Avisos', 'M6 16 V11 A6 6 0 0 1 18 11 V16 L19.5 18 H4.5 Z M10.5 21 H13.5'],
  help: ['Ajuda', `${circle(12, 12, 8.5)} M9.5 9.8 A2.5 2.5 0 1 1 13 12 C12.3 12.3 12 12.8 12 13.6 ${dot(12, 16.5)}`],
  info: ['Informação', `${circle(12, 12, 8.5)} M12 11.5 V16 ${dot(12, 8)}`],
  logout: ['Sair', 'M14 4 H6 V20 H14 M10 12 H20 M16.5 8.5 L20 12 L16.5 15.5'],
  route_distance: ['Distância', `${circle(6, 18, 2)} ${circle(18, 6, 2)} M8 18 H15 A3 3 0 0 0 15 12 H9 A3 3 0 0 1 9 6 H16`],
  trip_clock: ['Tempo', `${circle(12, 12, 8.5)} M12 7 V12 L15 14`],
  map: ['Local', `M12 21 C12 21 19 15 19 10 A7 7 0 0 0 5 10 C5 15 12 21 12 21 Z ${circle(12, 10, 2.5)}`],
  open_app: ['Abrir app', 'M13 5 H19 V11 M19 5 L11 13 M17 15 V19 H5 V7 H9'],
  platform_other: ['Outro app', `${rect(7, 3, 10, 18, 2)} M11 17.5 H13`],
  calendar: ['Calendário', `${rect(4, 5, 16, 15, 2)} M4 10 H20 M8 3 V7 M16 3 V7`],
  check: ['Confirmar', 'M5 12.5 L9.5 17 L19 7.5'],
  close: ['Fechar', 'M6 6 L18 18 M18 6 L6 18'],
  close_panel: ['Recolher', 'M6 6 L18 18 M18 6 L6 18'],
  chevron_left: ['Anterior', 'M14.5 6 L8.5 12 L14.5 18'],
  chevron_right: ['Próximo', 'M9.5 6 L15.5 12 L9.5 18'],
  expand_less: ['Recolher', 'M6 14.5 L12 8.5 L18 14.5'],
  expand_more: ['Expandir', 'M6 9.5 L12 15.5 L18 9.5'],
  edit: ['Editar', 'M5 19 L6 15 L16 5 L19 8 L9 18 Z'],
  trash: ['Excluir', 'M4 7 H20 M9 7 V4 H15 V7 M6 7 L7 20 H17 L18 7 M10 11 V16 M14 11 V16'],
  copy: ['Copiar', `${rect(9, 9, 11, 11, 2)} M15 5.5 A1.5 1.5 0 0 0 13.5 4 H5.5 A1.5 1.5 0 0 0 4 5.5 V13.5 A1.5 1.5 0 0 0 5.5 15`],
  share: ['Compartilhar', `${circle(18, 5.5, 2.5)} ${circle(6, 12, 2.5)} ${circle(18, 18.5, 2.5)} M8.3 10.8 L15.7 6.7 M8.3 13.2 L15.7 17.3`],
  download: ['Baixar', 'M12 4 V15 M7.5 11 L12 15.5 L16.5 11 M5 20 H19'],
  upload: ['Enviar', 'M12 16 V5 M7.5 9 L12 4.5 L16.5 9 M5 20 H19'],
  refresh: ['Atualizar', 'M20 11 A8 8 0 0 0 5.7 7 L4 9 M4 4.5 V9 H8.5 M4 13 A8 8 0 0 0 18.3 17 L20 15 M20 19.5 V15 H15.5'],
  camera: ['Câmera', `${rect(3, 7, 12.5, 11, 2.5)} M15.5 11 L21 8 V17 L15.5 14`],
  camera_flip: ['Trocar câmera', 'M4.5 10 A8 8 0 0 1 18.5 7.5 M19.5 3.5 V8 H15 M19.5 14 A8 8 0 0 1 5.5 16.5 M4.5 20.5 V16 H9'],
  flash: ['Flash', 'M13 3 L6 13.5 H11.5 L10.5 21 L18 10.5 H12.5 Z'],
  floating_window: ['Janela flutuante', `${rect(3, 5, 18, 14, 2)} ${rect(12, 11, 6, 5, 1)}`],
  background: ['Segundo plano', 'M12 4 L20.5 8.5 L12 13 L3.5 8.5 Z M4 12.5 L12 17 L20 12.5 M4 16 L12 20.5 L20 16'],
  move: ['Mover', 'M12 3.5 V20.5 M3.5 12 H20.5 M9.5 6 L12 3.5 L14.5 6 M9.5 18 L12 20.5 L14.5 18 M6 9.5 L3.5 12 L6 14.5 M18 9.5 L20.5 12 L18 14.5'],
  resize: ['Tamanho', 'M14 4 H20 V10 M10 20 H4 V14 M20 4 L13.5 10.5 M4 20 L10.5 13.5'],
  stop: ['Parar', rect(6, 6, 12, 12, 2)],
  sun: ['Tema claro', `${circle(12, 12, 4)} M12 2.5 V4.5 M12 19.5 V21.5 M2.5 12 H4.5 M19.5 12 H21.5 M5.3 5.3 L6.7 6.7 M17.3 17.3 L18.7 18.7 M5.3 18.7 L6.7 17.3 M17.3 6.7 L18.7 5.3`],
  moon: ['Tema escuro', 'M19.5 14.5 A8 8 0 0 1 9.5 4.5 A8 8 0 1 0 19.5 14.5 Z'],
};

const INK = '#10202B', WHITE = '#FFFFFF', PETROL = '#0B4F6C', MINT = '#7FE3A6';

// The verdict never depends on color alone: each one also has its own outline and symbol.
const statuses = {
  good: ['Compensa', [{ d: circle(12, 12, 10), fill: '#0C7538' }, { d: 'M7.5 12.5 L10.7 15.7 L16.5 9', stroke: WHITE }]],
  attention: ['Atenção', [{ d: 'M12 3.5 L21.5 20 H2.5 Z', fill: '#F2B200', stroke: '#F2B200' }, { d: `M12 9 V14 ${dot(12, 17)}`, stroke: INK }]],
  bad: ['Não compensa', [{ d: 'M8 2 H16 L22 8 V16 L16 22 H8 L2 16 V8 Z', fill: '#B3261E' }, { d: 'M8.5 8.5 L15.5 15.5 M15.5 8.5 L8.5 15.5', stroke: WHITE }]],
  unknown: ['Sem dados', [{ d: circle(12, 12, 10), fill: '#5B6B76' }, { d: `M9.5 9.8 A2.5 2.5 0 1 1 13 12 C12.3 12.3 12 12.8 12 13.6 ${dot(12, 16.8)}`, stroke: WHITE }]],
};

// Brand mark on a 48 x 48 grid: the "giro" is the turning arrow, the "certo" is the check.
const markTurn = 'M38.9 25.3 A15 15 0 1 1 25.3 9.06 M22 4.6 L26.6 9.1 L22 13.6';
const markCheck = 'M17 24 L23.5 30.5 L38 14.5';
const mark = (turn, check, width = 4.5) => [
  { d: markTurn, stroke: turn, width }, { d: markCheck, stroke: check, width: width + 0.5 },
];

const androidColor = (hex) => (hex ? `#FF${hex.slice(1)}` : '@android:color/transparent');
const androidPath = (p) => `<path android:pathData="${p.d}" android:fillColor="${androidColor(p.fill)}"` +
  (p.stroke ? ` android:strokeColor="${androidColor(p.stroke)}" android:strokeWidth="${p.width ?? 2}" android:strokeLineCap="round" android:strokeLineJoin="round"` : '') + ' />';
const svgPath = (p) => `<path d="${p.d}" fill="${p.fill ?? 'none'}"` +
  (p.stroke ? ` stroke="${p.stroke}" stroke-width="${p.width ?? 2}" stroke-linecap="round" stroke-linejoin="round"` : '') + '/>';

function vector(name, paths, { size = 24, viewport = size, group = '' } = {}) {
  const body = paths.map((p) => '    ' + androidPath(p)).join('\n');
  writeFileSync(join(drawable, `${name}.xml`),
    `<!-- Generated by scripts/generate-icons.mjs. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="${size}dp" android:height="${size}dp" android:viewportWidth="${viewport}" android:viewportHeight="${viewport}">
${group ? `    <group ${group}>\n${body}\n    </group>` : body}
</vector>
`);
}
const svg = (paths, box = 24) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${box} ${box}">${paths.map(svgPath).join('')}</svg>`;
const saveSvg = (name, paths, box) => writeFileSync(join(svgDir, `${name}.svg`), svg(paths, box) + '\n');

const linePaths = (d, color) => [{ d, stroke: color }];
for (const [name, [, d]] of Object.entries(icons)) {
  vector(`ic_${name}`, linePaths(d, '#000000'));
  saveSvg(name, linePaths(d, 'currentColor'));
}
for (const [name, [, paths]] of Object.entries(statuses)) {
  vector(`ic_status_${name}`, paths);
  saveSvg(`status_${name}`, paths);
}
const brand = [{ d: rect(0, 0, 48, 48, 12), fill: PETROL }, ...mark(WHITE, MINT)];
vector('ic_girocerto_brand', brand, { size: 48 });
saveSvg('marca', brand, 48);
vector('ic_notification', mark(WHITE, WHITE), { size: 24, viewport: 48 });
// 108 dp adaptive canvas; the mark stays inside the 66 dp safe zone.
const launcher = { size: 108, group: 'android:translateX="18" android:translateY="18" android:scaleX="1.5" android:scaleY="1.5"' };
vector('ic_launcher_foreground', mark(WHITE, MINT), launcher);
vector('ic_launcher_monochrome', mark(WHITE, WHITE), launcher);

// ---------------------------------------------------------------- visual guide
const palette = {
  claro: { fundo: '#F2F5F7', superfície: '#FFFFFF', 'superfície 2': '#E3EAEE', contorno: '#C3D0D8', texto: INK, 'texto suave': '#4A5C68', marca: PETROL, compensa: '#0C7538', atenção: '#805300', 'não compensa': '#B3261E' },
  escuro: { fundo: '#0B1318', superfície: '#142028', 'superfície 2': '#20303A', contorno: '#364A57', texto: '#F1F6F9', 'texto suave': '#A9BAC6', marca: '#7CC8EA', compensa: '#7FE3A6', atenção: '#FFC94A', 'não compensa': '#FF9288' },
};
const swatches = (mode) => Object.entries(palette[mode]).map(([n, c]) => `<div class="sw"><i style="background:${c}"></i><b>${n}</b><code>${c}</code></div>`).join('');
const grid = Object.values(icons).map(([label, d]) => `<div class="ic">${svg(linePaths(d, 'currentColor'))}<span>${label}</span></div>`).join('');
const verdicts = Object.values(statuses).map(([label, p]) => `<div class="ic st">${svg(p)}<span>${label}</span></div>`).join('');
const voice = [
  ['Diga o resultado, depois a conta', 'Não compensa. Sobram R$ 2,10.', 'Análise concluída com rentabilidade negativa'],
  ['Use a palavra do motorista', 'Quanto você quer ganhar na semana?', 'Defina sua meta líquida semanal'],
  ['O botão diz o que acontece', 'Salvar o dia', 'Confirmar fechamento'],
  ['Erro explica a saída', 'Sem internet. Confira a conexão e tente de novo.', 'Google: IOException'],
].map(([r, y, n]) => `<tr><td>${r}</td><td>${y}</td><td>${n}</td></tr>`).join('');
writeFileSync(join(root, 'design/guia-visual.html'), `<!DOCTYPE html>
<html lang="pt-BR"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Giro Certo: guia visual</title>
<style>
body{margin:0;font:16px/1.5 Roboto,system-ui,sans-serif;background:#F2F5F7;color:${INK}}
main{max-width:1040px;margin:auto;padding:40px 24px}
header{display:flex;gap:20px;align-items:center}header svg{width:96px;height:96px;flex:none}
h1{margin:0;font-size:36px;line-height:1.1}h2{margin:44px 0 12px;font-size:22px}p{max-width:65ch;margin:6px 0}
.grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(104px,1fr));gap:4px;background:#fff;border-radius:16px;padding:16px}
.ic{display:flex;flex-direction:column;align-items:center;gap:6px;padding:12px 4px;font-size:13px;text-align:center}.ic svg{width:32px;height:32px}.st svg{width:48px;height:48px}
.pal{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:12px;padding:16px;border-radius:16px}
.sw{font-size:13px;display:grid}.sw i{height:48px;border-radius:8px;border:1px solid #8a9aa4}.dark{background:#0B1318;color:#F1F6F9}
.table{overflow-x:auto}table{border-collapse:collapse;width:100%;background:#fff;border-radius:16px}td,th{padding:12px 16px;text-align:left;vertical-align:top;border-bottom:1px solid #E3EAEE}
</style><main>
<header>${svg(brand, 48)}<div><h1>Giro Certo</h1><p>O giro é a seta. O certo é o visto. O verde do visto é o mesmo de “compensa”.</p></div></header>
<h2>Avaliação da corrida</h2><p>Cada resposta tem cor, formato e palavra próprios, para quem não distingue cores e para quem olha de relance.</p><div class="grid">${verdicts}</div>
<h2>Cores</h2><p>O azul-petróleo é a única cor de marca. Verde, amarelo e vermelho só aparecem para avaliar corridas e resultados.</p>
<div class="pal" style="background:#fff">${swatches('claro')}</div><br><div class="pal dark">${swatches('escuro')}</div>
<h2>Ícones</h2><p>Grade de 24, linha de 2, pontas redondas. Sempre acompanhados de texto na navegação.</p><div class="grid">${grid}</div>
<h2>Jeito de falar</h2><div class="table"><table><tr><th>Regra</th><th>Assim</th><th>Assim não</th></tr>${voice}</table></div>
</main></html>
`);

// ---------------------------------------------------------------- contrast check
const lum = (hex) => { const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4)); return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]; };
const contrast = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };
let failed = false;
for (const [mode, c] of Object.entries(palette)) {
  for (const text of ['texto', 'texto suave', 'marca', 'compensa', 'atenção', 'não compensa']) {
    for (const bg of ['fundo', 'superfície', 'superfície 2']) {
      const ratio = contrast(c[text], c[bg]);
      if (ratio < 4.5) { failed = true; console.error(`${mode}: ${text} sobre ${bg} = ${ratio.toFixed(2)} (mínimo 4,5)`); }
    }
  }
}
console.log(`${Object.keys(icons).length} ícones, ${Object.keys(statuses).length} avaliações. Contraste ${failed ? 'REPROVADO' : 'ok'}.`);
process.exitCode = failed ? 1 : 0;
