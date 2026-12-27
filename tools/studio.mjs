// Original Vyu Studio wallpaper plates. Build-time drawing, no network or mobile dependencies.
// Run 'node tools/studio.mjs OUT_DIR' with Node, librsvg and FFmpeg (libwebp).
// Source coordinates are 1080 by 2400. A seed makes every line reproducible.
import { execFileSync } from "node:child_process";
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
const out = process.argv[2];
if (!out) throw Error("Pass a destination folder");
mkdirSync(out, { recursive: true });
let seed, s;
const rnd = () =>
  (seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 4294967296;
const { sin, cos, PI, abs } = Math;
const n = (x) => Number(x.toFixed(2));
const add = (t) => s.push(t);
const path = (d, fill, alpha = 1) =>
  add(`<path d="${d}" fill="${fill}" fill-opacity="${alpha}"/>`);
const line = (d, color, w = 1, a = 1) =>
  add(
    `<path d="${d}" fill="none" stroke="${color}" stroke-width="${w}" stroke-opacity="${a}"/>`,
  );
const pts = (arr) => "M" + arr.map(([x, y]) => n(x) + " " + n(y)).join("L");
const disk = (x, y, r, c, a = 1) =>
  add(
    `<circle cx="${n(x)}" cy="${n(y)}" r="${n(r)}" fill="${c}" fill-opacity="${n(a)}"/>`,
  );
const group = (transform = "", options = "") =>
  add(`<g transform="${transform}" ${options}>`);
const end = () => add("</g>");
const rect = (x, y, w, h, c, a = 1) =>
  add(
    `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${c}" fill-opacity="${a}"/>`,
  );
function grad(id, stops, attrs = 'x2="0" y2="1"') {
  add(`<defs><linearGradient id="${id}" ${attrs}>`);
  for (const [at, c] of stops) add(`<stop offset="${at}" stop-color="${c}"/>`);
  add("</linearGradient></defs>");
  return "url(#" + id + ")";
}
function clip(id, d) {
  add(`<defs><clipPath id="${id}"><path d="${d}"/></clipPath></defs>`);
  group("", 'clip-path="url(#' + id + ')"');
}
// A fine, uneven field of ink on the paper. More detail along the image than behind labels.
function fleck(c, count, alpha, y0 = 1100, y1 = 2140) {
  for (let i = 0; i < count; i++) {
    const x = rnd() * 1080,
      y = y0 + rnd() * (y1 - y0),
      l = 1 + rnd() ** 4 * 6;
    line(
      `M${n(x)} ${n(y)}l${n(l)} ${n(0.8 - rnd() * 2)}`,
      c,
      n(0.5 + rnd() * 1.6),
      n(
        alpha *
          (0.25 + rnd() * 0.75) *
          Math.min(1, (y - y0) / 155, (y1 - y) / 150),
      ),
    );
  }
}
function koi() {
  const ink = "#181d20",
    paper = "#f6eddb",
    red = "#de3c1c";
  rect(
    0,
    0,
    1080,
    2400,
    grad("washi", [
      [0, "#e7dfcf"],
      [0.43, "#faf1de"],
      [0.69, "#f4e9d6"],
      [1, "#e3d6bf"],
    ]),
  );
  for (const [x, y, r] of [
    [754, 1340, 209],
    [316, 1635, 248],
    [68, 1307, 59],
    [1050, 1780, 99],
  ]) {
    for (let i = 0; i < 15; i++) {
      const angle = rnd() * 360,
        rr = n(r + i * 10 + i * i * 0.5);
      group("translate(" + x + " " + y + ") rotate(" + angle + ")");
      line(
        `M${-rr} 0A${rr} ${rr} 0 1 1 0 ${rr}`,
        "#67675b",
        n(1 + rnd() * 2.3),
        n(0.25 - 0.012 * i),
      );
      end();
    }
  }
  for (let i = 0; i < 33; i++) {
    const t = rnd() * PI * 2,
      r = 225 + rnd() * 280;
    const x = 540 + cos(t) * r,
      y = 1504 + sin(t) * r * 0.84;
    const l = 5 + rnd() ** 2 * 34;
    group(`translate(${n(x)} ${n(y)}) rotate(${n(t * 57 + 120)})`);
    path(
      `M0 0Q${l * 0.45} -10 ${l} -1Q${l * 0.4} 9 0 0`,
      i % 3 === 0 ? "#b29555" : "#dba449",
      0.7,
    );
    end();
  }
  function carp(id, dark) {
    const base = dark ? ink : "#fffaf0",
      spot = dark ? "#efdec1" : ink;
    // Forked tail and combed fins, seen from above.
    const fins = [
      "M688 1660C595 1710 539 1589 424 1747Q525 1696 566 1753Q541 1784 464 1789C563 1867 625 1715 707 1705Z",
      "M759 1387Q662 1379 643 1480Q676 1503 738 1461L779 1443Z",
      "M828 1354Q907 1302 941 1391Q948 1435 878 1434L832 1424Z",
      "M773 1548Q743 1549 712 1622Q731 1639 799 1601Z",
      "M846 1548Q879 1579 855 1643Q832 1651 816 1604Z",
    ];
    fins.forEach((d, i) => {
      path(d, dark ? ink : "#e6d7b7", i === 0 ? 0.94 : 0.84);
      line(d, dark ? ink : "#927959", 2);
      clip("fin" + id + i, d);
      if (i === 0)
        for (let j = 0; j < 32; j++) {
          line(
            `M703 1678 Q630 ${1679 + j} ${583 - j * 3} ${1660 + j * 4} T430 ${1770 + j * 3}`,
            dark ? paper : ink,
            1.4,
            0.48,
          );
        }
      else
        for (let j = 0; j < 19; j++) {
          const right = i % 2 === 0;
          const x = i < 3 ? (right ? 827 : 771) : right ? 820 : 792,
            y = i < 3 ? 1380 : 1554;
          line(
            `M${x} ${y} q${right ? 77 : -70} ${-65 + j * 8} ${right ? 130 : -130} ${-12 + j * 9}`,
            dark ? paper : ink,
            1.3,
            0.43,
          );
        }
      end();
    });
    const body =
      "M675 1232C689 1199 769 1226 819 1285C923 1406 867 1577 752 1655Q707 1684 664 1711Q647 1705 643 1679C747 1623 788 1533 740 1417C710 1351 646 1283 675 1232Z";
    path(body, base);
    line(body, dark ? ink : "#ad9265", 3);
    clip("carp" + id, body);
    if (dark) {
      path(
        "M657 1297Q693 1349 733 1314T791 1344Q777 1366 862 1383L840 1448Q792 1431 786 1491L734 1485Z",
        spot,
      );
      path("M898 1500Q826 1492 840 1544T760 1644L877 1651Z", spot);
      path("M629 1685L718 1621L701 1674L630 1730Z", spot);
      path("M662 1251C668 1191 758 1208 763 1253S702 1326 662 1251Z", red);
      path("M821 1390Q750 1383 771 1432Q805 1473 818 1415Z", red);
    } else {
      path(
        "M696 1199C722 1263 657 1273 719 1341S742 1313 796 1365C831 1391 873 1332 824 1281L790 1181Z",
        red,
      );
      path(
        "M751 1393C760 1325 821 1391 804 1422S849 1450 805 1508Q779 1538 742 1472Z",
        red,
      );
      path(
        "M872 1369Q816 1394 838 1430T807 1551Q805 1582 829 1590L890 1508Z",
        red,
      );
      path("M731 1531Q794 1518 804 1580L779 1604Q776 1652 694 1640Z", red);
      path("M739 1674L695 1650L627 1690L651 1704Z", red);
      path(
        "M802 1265Q768 1270 788 1310T831 1323L812 1278ZM783 1434Q784 1408 807 1435L801 1470Q777 1479 783 1434ZM764 1606Q784 1589 778 1624L741 1641Z",
        ink,
      );
    }
    for (let row = 0; row < 35; row++) {
      const t = row / 34,
        y = 1338 + 346 * t,
        center = 769 + 54 * sin(t * 4.27) - 55 * t * t;
      for (let k = -9; k < 10; k++) {
        const w = 8.6 - 4 * t * t,
          x = center + (k * 2 + (row % 2)) * w;
        line(
          `M${x - w} ${y}q${w} ${15 - t * 5} ${2 * w} 0`,
          dark ? paper : "#642518",
          1.3,
          0.32,
        );
      }
    }
    path(
      "M776 1351Q822 1406 809 1469Q798 1520 775 1572Q836 1492 816 1435Z",
      dark ? paper : ink,
      0.52,
    );
    line("M766 1350Q821 1415 805 1489Q787 1561 741 1610", paper, 3, 0.72);
    line(
      "M706 1345Q746 1354 751 1301Q779 1321 837 1306",
      dark ? paper : ink,
      2,
      0.58,
    );
    end();
    for (const [x, y] of [
      [680, 1290],
      [743, 1229],
    ]) {
      disk(x, y, 8, "#dcb270");
      disk(x, y, 5, ink);
      disk(x - 2, y, 1.8, paper);
    }
    line("M672 1253Q651 1256 653 1271M698 1218Q693 1202 674 1205", ink, 2.4);
  }
  carp("a", false);
  group("translate(1080 3010) rotate(180)");
  carp("b", true);
  end();
  fleck("#745533", 15800, 0.22, 0, 2400);
  fleck(paper, 6800, 0.52, 1130, 1890);
}
function apex() {
  const black = "#121316",
    bone = "#ffefcd";
  rect(
    0,
    0,
    1080,
    2400,
    grad("ink", [
      [0, "#0b0c0e"],
      [0.55, "#1a1a1d"],
      [1, "#090a0c"],
    ]),
  );
  // Long track edges go off the page. Nested concentric bends keep stripe width constant.
  group("translate(620 1488) rotate(51)");
  const hairpin = "M-204 1270V0a204 204 0 1 1 408 0V1100";
  for (let j = 0; j < 19; j++) line(hairpin, "#d8d7d2", 384 + j * 22, 0.006);
  for (let j = 0; j < 17; j++) {
    const r = 388 + j * 13;
    line(
      `M${-r} 1354V0a${r} ${r} 0 1 1 ${r * 2} 0V1100`,
      bone,
      1.35,
      j === 0 ? 0.54 : 0.24 - j * 0.012,
    );
  }
  const stripes = ["#ff5123", "#fb5723", "#ff7326", "#ff9e32", "#ffcc66", bone];
  // Six continuous offset ribbons.
  stripes.forEach((c, i) => {
    const r = [326, 243, 179, 131, 99, 78][i];
    const w = [88, 64, 48, 34, 20, 10][i];
    line(`M${-r} 1280V0A${r} ${r} 0 1 1 ${r} 0V1320`, c, w);
  });
  for (let j = 0; j < 5; j++)
    for (let k = 0; k < 4; k++) {
      if ((j + k) % 2 === 0)
        rect(-369 + k * 22, 387 + j * 22, 22.3, 22.3, black);
    }
  for (let i = -12; i <= 12; i++) {
    group("rotate(" + i * 5 + ")");
    rect(-1, -424, 2, i % 4 === 0 ? 31 : 12, bone, 0.86);
    end();
  }
  for (let i = 0; i < 44; i++) {
    rect(394, 406 + i * 10, i % 5 === 0 ? 32 : 13, 2, bone, 0.8);
  }
  end();
  fleck("#1e0b0a", 22000, 0.32);
  fleck("#ffecbf", 8700, 0.23);
}
function echo() {
  rect(
    0,
    0,
    1080,
    2400,
    grad("lilac", [
      [0, "#151126"],
      [0.42, "#211a3c"],
      [0.66, "#392854"],
      [1, "#100d1c"],
    ]),
  );
  // A ring bent into a saddle and viewed from the side. Each rib is a circle in
  // its own local frame. Occlusion gives the open net the structure of a shell.
  const tint = grad(
    "foil",
    [
      [0, "#82e8f6"],
      [0.22, "#b0adff"],
      [0.54, "#edc9ff"],
      [0.77, "#db8eff"],
      [1, "#8d70fc"],
    ],
    'x1="0.08" y1="0" x2="0.88" y2="1"',
  );
  const ring = [];
  for (let i = 0; i < 172; i++) {
    const u = (i * PI) / 86;
    const rad = 395 + 56 * cos(3 * u + 0.5),
      thick = 129 + 67 * sin(3 * u + 1.3);
    const shape = [];
    for (let j = 0; j <= 80; j++) {
      const a = (j * PI) / 40,
        r = rad + thick * cos(a),
        h = thick * sin(a) + 151 * sin(2 * u + 0.6);
      const x = cos(u) * r,
        y = 0.48 * sin(u) * r + 0.78 * h;
      shape.push([502 + x * 0.769 + y * 0.367, 1510 + y * 0.769 - x * 0.367]);
    }
    ring.push([sin(u) * rad - 90 * sin(2 * u + 0.6), pts(shape) + "Z"]);
  }
  for (const [z, d] of ring.sort((a, b) => a[0] - b[0])) {
    path(d, "#241740", 0.32);
    line(d, tint, 3.45, n(0.8 + z * 0.00041));
    line(d, "#fffdfc", 0.7, 0.56);
  }
  fleck("#e7ceff", 7880, 0.14, 500, 2250);
}

function himal() {
  const snow = "#fff4d6",
    ultramarine = "#184db0",
    navy = "#071e53";
  rect(
    0,
    0,
    1080,
    2400,
    grad("night", [
      [0, "#071b49"],
      [0.37, "#134280"],
      [0.515, "#227cca"],
      [0.64, "#86bdda"],
      [0.8, "#143877"],
      [1, "#061330"],
    ]),
  );
  for (let i = 0; i < 128; i++)
    disk(
      rnd() * 1080,
      740 + rnd() * 664,
      1 + rnd() ** 5 * 2.4,
      snow,
      0.22 + 0.55 * rnd(),
    );
  disk(745, 1335, 151, "#ffac67");
  disk(745, 1335, 145, "#ffb766");
  for (let j = 0; j < 23; j++) {
    let y = 1260 + rnd() * 232,
      x = rnd() * 1350 - 340,
      w = 80 + rnd() * 390;
    path(`M${x} ${y}l${w} -4l${-w * 0.5} 7Z`, snow, 0.55);
  }
  // Cut a branching ridge by hand, then break the edge like a dry printing block.
  function cut(points, rough = 6) {
    let curve = [points[0]];
    for (let j = 1; j < points.length; j++) {
      const [x, y] = points[j - 1],
        [b, c] = points[j],
        steps = Math.ceil(Math.hypot(b - x, c - y) / 6.5);
      for (let i = 1; i < steps; i++)
        curve.push([
          x + ((b - x) * i) / steps + (rnd() - 0.5) * rough,
          y + ((c - y) * i) / steps + (rnd() - 0.5) * rough * 1.6,
        ]);
      curve.push([b, c]);
    }
    return pts(curve);
  }
  function ridge(p, c, rough) {
    path(cut(p, rough) + "V2480H-16Z", c);
  }
  ridge(
    [
      [-10, 1466],
      [48, 1430],
      [63, 1450],
      [166, 1391],
      [245, 1463],
      [325, 1397],
      [612, 1426],
      [824, 1487],
      [915, 1449],
      [967, 1385],
      [1051, 1444],
      [1090, 1426],
    ],
    "#588ed0",
    14,
  );
  const crest = [
    [-10, 1614],
    [59, 1538],
    [86, 1548],
    [128, 1512],
    [151, 1524],
    [246, 1398],
    [265, 1404],
    [327, 1304],
    [358, 1282],
    [403, 1177],
    [441, 1225],
    [462, 1270],
    [499, 1240],
    [553, 1307],
    [567, 1312],
    [641, 1407],
    [681, 1395],
    [712, 1436],
    [736, 1439],
    [815, 1513],
    [846, 1504],
    [873, 1543],
    [927, 1505],
    [975, 1519],
    [1006, 1491],
    [1090, 1543],
  ];
  const m = cut(crest, 8) + "V2300H-20Z";
  path(m, ultramarine);
  clip("snow", m);
  for (const [i, [x, y]] of crest.entries()) {
    if (x < 0 || i % 2 === 0) continue;
    const len = 180 + rnd() * 246;
    path(
      cut(
        [
          [x, y - 15],
          [x - 63, y + len * 0.65],
          [x - 155, y + len],
          [x + 74, y + len * 0.6],
          [x + 15, y + 100],
        ],
        13,
      ),
      "#092965",
      0.74,
    );
  }
  const facets = [
    [
      [405, 1150],
      [388, 1282],
      [370, 1293],
      [348, 1399],
      [344, 1349],
      [308, 1435],
      [285, 1463],
      [270, 1460],
      [198, 1577],
      [210, 1528],
      [158, 1586],
      [176, 1537],
      [72, 1634],
      [183, 1432],
      [226, 1431],
      [293, 1288],
    ],
    [
      [405, 1175],
      [452, 1254],
      [452, 1310],
      [487, 1373],
      [459, 1351],
      [421, 1262],
      [408, 1269],
    ],
    [
      [500, 1230],
      [513, 1324],
      [501, 1318],
      [539, 1421],
      [480, 1365],
      [469, 1318],
      [441, 1308],
    ],
    [
      [559, 1296],
      [571, 1330],
      [571, 1380],
      [634, 1461],
      [629, 1494],
      [698, 1550],
      [612, 1515],
      [524, 1366],
      [517, 1297],
    ],
    [
      [673, 1380],
      [671, 1435],
      [650, 1447],
      [611, 1418],
    ],
    [
      [680, 1389],
      [722, 1425],
      [777, 1538],
      [714, 1485],
    ],
    [
      [927, 1482],
      [895, 1551],
      [847, 1601],
      [875, 1511],
    ],
    [
      [1006, 1474],
      [990, 1552],
      [866, 1654],
      [929, 1532],
    ],
    [
      [63, 1520],
      [49, 1581],
      [-25, 1660],
      [-4, 1543],
    ],
    [
      [163, 1495],
      [160, 1550],
      [79, 1603],
      [3, 1616],
      [70, 1523],
    ],
    [
      [373, 1456],
      [384, 1371],
      [298, 1567],
      [328, 1541],
      [294, 1610],
      [374, 1511],
      [462, 1554],
      [418, 1506],
      [415, 1461],
    ],
  ];
  for (const f of facets) path(cut(f, 12), snow);
  for (let j = 0; j < 860; j++) {
    const x = rnd() * 1090,
      y = 1190 + rnd() * 545;
    const dx = (x > 403 && x < 820 ? 1 : -1) * (4 + 42 * rnd()),
      dy = 12 + rnd() * 48;
    path(
      pts([
        [x, y],
        [x + dx, y + dy],
        [x + 12 * rnd() - 3, y + 4],
      ]) + "Z",
      j % 4 === 0 ? navy : snow,
      0.2 + rnd() * 0.57,
    );
  }
  end();
  ridge(
    [
      [-10, 1567],
      [107, 1638],
      [183, 1627],
      [268, 1676],
      [351, 1708],
      [530, 1754],
      [626, 1732],
      [777, 1702],
      [982, 1605],
      [1100, 1604],
    ],
    "#143779",
    14,
  );
  ridge(
    [
      [-10, 1660],
      [207, 1731],
      [421, 1801],
      [613, 1754],
      [684, 1749],
      [815, 1697],
      [945, 1673],
      [1095, 1595],
    ],
    navy,
    11,
  );
  ridge(
    [
      [-10, 1692],
      [80, 1723],
      [254, 1776],
      [403, 1853],
      [694, 1809],
      [1090, 1707],
    ],
    "#051434",
    12,
  );
  for (let i = 0; i < 520; i++) {
    const x = rnd() * 1080,
      y = 1955 - abs(x - 550) * 0.39 + rnd() * 115,
      h = 17 + rnd() ** 3 * 145;
    path(
      pts([
        [x - 11, y],
        [x, y - h],
        [x + 9, y],
      ]),
      "#030c26",
    );
  }
  ridge(
    [
      [-10, 1796],
      [197, 1860],
      [491, 1950],
      [661, 1937],
      [908, 1856],
      [1090, 1780],
    ],
    "#030c26",
    12,
  );
  for (const [x, y, w] of [
    [118, 1330, 24],
    [164, 1293, 16],
    [196, 1319, 14],
    [110, 1268, 11],
  ]) {
    group("translate(" + x + " " + y + ") scale(" + w / 20 + ")");
    path("M-25 -12Q-7 -10 0 1Q9 -8 22 -5Q11 -3 0 7Q-9 -6 -25 -12", navy);
    end();
  }
  fleck("#121439", 22500, 0.31, 1050, 1820);
  fleck(snow, 16500, 0.28, 890, 1860);
}
for (const draw of [himal, koi, apex, echo]) {
  seed = 982476;
  s = ['<svg xmlns="http://www.w3.org/2000/svg" width="1080" height="2400">'];
  draw();
  add("</svg>");
  const name = join(out, "art_" + draw.name);
  const svg = s.join("\n");
  if (process.env.SAVE_SVG) writeFileSync(name + ".svg", svg);
  const png = execFileSync("rsvg-convert", ["--zoom=1.5"], {
    input: svg,
    maxBuffer: 32000000,
  });
  execFileSync(
    "ffmpeg",
    [
      "-loglevel",
      "error",
      "-y",
      "-i",
      "pipe:0",
      "-vf",
      "scale=1080:2400:flags=lanczos",
      "-c:v",
      "libwebp",
      "-quality",
      "88",
      "-compression_level",
      "6",
      name + ".webp",
    ],
    { input: png },
  );
}
