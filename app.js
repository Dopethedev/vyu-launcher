'use strict';
const $ = (sel, scope = document) => scope.querySelector(sel);
const $$ = (sel, scope = document) => [...scope.querySelectorAll(sel)];
const root = document.documentElement;
const mast = $('.mast');
const stage = $('.showcase');
const reduce = matchMedia('(prefers-reduced-motion: reduce)');
const mobile = matchMedia('(max-width: 795px)');
let paused = reduce.matches;
let heroVisible = true;
let opener = null;
const gallery = $('#gallery');
const video = $('video');
let currentTheme = 0;
const themeItems = $$('.look');

const appGlyph = (name) => '<div class="icon"><svg><use href="#' + name + '"/></svg></div>';
$('.apps').innerHTML = [
  ['music', 'Music'],
  ['photos', 'Photos'],
  ['map', 'Maps'],
  ['calendar', 'Calendar'],
  ['mail', 'Mail'],
  ['yt', 'YouTube'],
  ['folder', 'Files'],
  ['settings', 'Settings'],
]
  .map(([id, label]) => '<div class="app">' + appGlyph(id) + label + '</div>')
  .join('');
$('.dock').innerHTML = ['phone', 'chat', 'browser', 'camera'].map(appGlyph).join('');

const toggle = $('.toggle');
const nav = $$('nav a');
const sections = nav.map((link) => $(link.hash));
const device = $('.device');
const reflection = $('.reflection');
const screenFace = $('.screen');
const motionButton = $('.motion');
const activeAnimations = new Set();
const smooth = 'cubic-bezier(.18,.8,.24,1)';

function play(node, frames, duration = 360, delay = 0) {
  if (paused || !node.animate || document.hidden) return;
  const a = node.animate(frames, { duration, delay, easing: smooth, fill: 'backwards' });
  activeAnimations.add(a);
  a.onfinish = a.oncancel = () => activeAnimations.delete(a);
  return a;
}

function menu(open) {
  if (open === mast.classList.contains('expanded')) return;
  toggle.setAttribute('aria-expanded', String(open));
  mast.classList.toggle('expanded', open);
  toggle.setAttribute('aria-label', open ? 'Close navigation' : 'Open navigation');
  sleepIfHidden();
}
toggle.addEventListener('click', () => menu(!mast.classList.contains('expanded')));
const listen = (query, callback) =>
  query.addEventListener ? query.addEventListener('change', callback) : query.addListener(callback);
listen(mobile, () => menu(false));
mast.addEventListener('click', (e) => {
  if (!e.target.closest('.toggle')) menu(false);
});
mast.addEventListener('focusout', (e) => {
  if (e.relatedTarget && !mast.contains(e.relatedTarget)) menu(false);
});
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape' && mast.classList.contains('expanded')) {
    menu(false);
    toggle.focus();
  }
  if (!gallery.open || e.altKey || e.ctrlKey || e.metaKey) return;
  if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return;
  e.preventDefault();
  stepGallery(e.key === 'ArrowRight' ? 1 : -1);
});

// Scroll handlers only compare numbers. Rebuild the thresholds when content reflows.
let pending = 0,
  dirty = true,
  stops = [],
  end = Infinity,
  activeLink = 0;
function updateNav() {
  pending = 0;
  const y = scrollY;
  if (dirty) {
    stops = sections.map((s) => s.getBoundingClientRect().top + y - innerHeight * 0.36);
    end = root.scrollHeight - innerHeight - 3;
    dirty = false;
  }
  mast.classList.toggle('scrolled', y > 28);
  let at = nav.length - 1;
  if (y < end) while (at > 0 && y < stops[at]) at--;
  if (at !== activeLink) {
    nav[activeLink].removeAttribute('aria-current');
    nav[at].setAttribute('aria-current', 'location');
    activeLink = at;
  }
}
function navFrame() {
  if (!pending) pending = requestAnimationFrame(updateNav);
}
function remeasure() {
  dirty = true;
  navFrame();
}
addEventListener('scroll', navFrame, { passive: true });
addEventListener('resize', remeasure);
addEventListener('pageshow', remeasure);
if ('ResizeObserver' in window) {
  const sizes = new ResizeObserver(remeasure);
  [...sections, $('footer')].forEach((el) => sizes.observe(el));
} else {
  addEventListener('load', remeasure);
  document.addEventListener('toggle', remeasure, true);
}
updateNav();

// Only schedule a clock tick for the next minute, and only while Aurora is on screen.
let tick;
const dateFormat = new Intl.DateTimeFormat('en-US', { month: 'long', weekday: 'long', day: 'numeric' });
function clock() {
  clearTimeout(tick);
  if (root.classList.contains('sleep') || root.dataset.scene !== 'aurora') return;
  const now = new Date();
  const today = dateFormat.format(now);
  const time = [now.getHours(), now.getMinutes()].map((v) => String(v).padStart(2, '0')).join(':');
  if ($('.clock div').textContent !== time || $('.clock span').textContent !== today) {
    $('.status span').textContent = $('.clock div').textContent = time;
    $('.clock span').textContent = today;
    $('#day').textContent = String(now.getDate());
  }
  if (!paused) tick = setTimeout(clock, 60020 - (now.getTime() % 60000));
}

// A single scheduled write for pointer movement. Avoid layout work on repeated mouse events.
let tiltFrame = 0,
  px,
  py,
  bounds;
function clearTilt() {
  bounds = null;
  cancelAnimationFrame(tiltFrame);
  tiltFrame = 0;
  device.style.removeProperty('transform');
  reflection.style.removeProperty('transform');
}
function tilt() {
  tiltFrame = 0;
  if (!bounds) bounds = stage.getBoundingClientRect();
  const x = (px - bounds.left) / bounds.width - 0.5,
    y = (py - bounds.top) / bounds.height - 0.5;
  device.style.transform =
    'rotateZ(' + (10 - 2 * x) + 'deg) rotateY(' + (-14 + x * 15) + 'deg) rotateX(' + (5 - y * 10) + 'deg)';
  reflection.style.transform = 'translateX(' + (-38 + 71 * x + 10 * y) + '%) skewX(-18deg)';
}
stage.addEventListener('pointermove', (e) => {
  if (paused || mobile.matches || e.pointerType !== 'mouse' || root.classList.contains('sleep')) return;
  px = e.clientX;
  py = e.clientY;
  if (!tiltFrame) tiltFrame = requestAnimationFrame(tilt);
});
stage.addEventListener('pointerleave', clearTilt);
addEventListener('resize', clearTilt);
addEventListener(
  'scroll',
  () => {
    if (bounds) clearTilt();
  },
  { passive: true },
);

function sleepIfHidden() {
  const sleep = !heroVisible || document.hidden || mast.classList.contains('expanded') || !!$('dialog[open]');
  root.classList.toggle('sleep', sleep);
  if (sleep) {
    clearTilt();
    for (const a of activeAnimations) if (stage.contains(a.effect?.target)) a.finish();
  }
  if (document.hidden && !video.paused) video.pause();
  clock();
}
function motion(value) {
  paused = value;
  root.classList.toggle('paused', paused);
  if (paused) {
    root.classList.add('settled');
    clearTilt();
    for (const animation of activeAnimations) animation.finish();
  }
  motionButton.title = paused ? 'Play motion' : 'Pause motion';
  motionButton.setAttribute('aria-label', motionButton.title);
  $('use', motionButton).setAttribute('href', paused ? '#play' : '#pause');
  clock();
}
motion(paused);
motionButton.addEventListener('click', () => motion(!paused));
listen(reduce, () => motion(reduce.matches));
document.addEventListener('visibilitychange', sleepIfHidden);
addEventListener('pageshow', sleepIfHidden);

function onApproach(el, callback, margin = '0px') {
  if (!('IntersectionObserver' in window)) {
    callback();
    return;
  }
  const io = new IntersectionObserver(
    (entries) => {
      if (!entries.some((e) => e.isIntersecting)) return;
      io.disconnect();
      callback();
    },
    { rootMargin: margin },
  );
  io.observe(el);
}
if ('IntersectionObserver' in window) {
  new IntersectionObserver(
    ([entry]) => {
      heroVisible = entry.isIntersecting;
      sleepIfHidden();
    },
    { rootMargin: '-84px 0px 0px' },
  ).observe($('.hero'));
}
for (const section of $$('.reveal')) {
  onApproach(section, () => {
    const parts = section.matches('.looks') ? $$('.look', section) : [section];
    parts.forEach((part, i) =>
      play(
        part,
        [
          { opacity: 0.36, transform: 'translateY(17px)' },
          { opacity: 1, transform: 'none' },
        ],
        500,
        i * 44,
      ),
    );
  });
}

// Outside the modal, vertical scrolling stays native. Pinch gestures never advance a preview.
function swipe(target, step) {
  let start,
    frame = 0,
    dx = 0;
  const surface = target === device ? $('.float') : target;
  const reset = () => {
    start = null;
    cancelAnimationFrame(frame);
    frame = 0;
    surface.classList.remove('dragging');
    surface.style.removeProperty('translate');
  };
  target.addEventListener('pointerdown', (e) => {
    if (!e.isPrimary || e.button !== 0) {
      reset();
      return;
    }
    start = { id: e.pointerId, x: e.clientX, y: e.clientY };
    target.setPointerCapture(e.pointerId);
  });
  target.addEventListener('pointermove', (e) => {
    if (!start || e.pointerId !== start.id) return;
    dx = e.clientX - start.x;
    if (Math.abs(dx) < 6 || Math.abs(dx) < Math.abs(e.clientY - start.y) || paused) return;
    if (!frame)
      frame = requestAnimationFrame(() => {
        frame = 0;
        surface.classList.add('dragging');
        surface.style.translate = Math.tanh(dx / 95) * 26 + 'px 0';
      });
  });
  target.addEventListener('pointerup', (e) => {
    if (!start || e.pointerId !== start.id) return;
    const x = e.clientX - start.x,
      y = e.clientY - start.y;
    reset();
    if (Math.abs(x) > 36 && Math.abs(x) > Math.abs(y) * 1.4) step(x < 0 ? 1 : -1);
  });
  for (const event of ['lostpointercapture', 'pointercancel']) target.addEventListener(event, reset);
}
function keys(container, buttons, select) {
  container.addEventListener('keydown', (e) => {
    if (e.altKey || e.ctrlKey || e.metaKey) return;
    const i = buttons.indexOf(e.target);
    if (i < 0) return;
    const lookup = { ArrowLeft: i - 1, ArrowRight: i + 1, Home: 0, End: buttons.length - 1 };
    if (!(e.key in lookup)) return;
    e.preventDefault();
    const next = (lookup[e.key] + buttons.length) % buttons.length;
    buttons[next].focus({ preventScroll: true });
    select(next);
  });
}
function mark(buttons, idx) {
  buttons.forEach((el, i) => el.setAttribute('aria-pressed', String(idx === i)));
}

// Decode away from the displayed frame. Keep the outgoing image until the new one is ready.
async function loadImage(url, alt) {
  const img = new Image();
  img.alt = alt;
  img.width = 1080;
  img.height = 2400;
  img.draggable = false;
  img.decoding = 'async';
  img.src = url;
  if (img.decode) await img.decode();
  else if (!img.complete)
    await new Promise((resolve, reject) => {
      img.onload = resolve;
      img.onerror = reject;
    });
  if (!img.naturalWidth) throw Error('Image unavailable');
  return img;
}
let noteTimer;
function failed() {
  const note = $(gallery.open ? '#gallery .notice' : 'main .notice');
  clearTimeout(noteTimer);
  $$('.notice').forEach((el) => (el.textContent = ''));
  note.textContent = 'Couldn’t load that preview. Try again.';
  noteTimer = setTimeout(() => (note.textContent = ''), 3500);
}
function swap(frame, img, dir = 0, delay = 0) {
  $(gallery.open ? '#gallery .notice' : 'main .notice').textContent = '';
  const previous = $('img', frame);
  if (previous?.src === img.src && previous.naturalWidth) return;
  // One transient layer even when switching repeatedly.
  $('.outgoing', frame)?.remove();
  frame.prepend(img);
  if (!previous) return;
  if (!previous.naturalWidth || paused) {
    previous.remove();
    return;
  }
  previous.setAttribute('aria-hidden', 'true');
  previous.classList.add('outgoing');
  const animation = play(
    previous,
    [
      { opacity: 1, transform: 'none' },
      { opacity: 0, transform: 'translateX(' + -dir * 5 + '%) scale(1.025)' },
    ],
    320,
    delay,
  );
  const clean = () => previous.remove();
  if (animation) animation.finished.then(clean, clean);
  else clean();
}
const swatches = $$('[data-wall]');
let chosen = 0,
  desired = 0,
  sceneRequest = 0;
async function wallpaper(idx) {
  const id = ++sceneRequest;
  desired = idx;
  stage.removeAttribute('aria-busy');
  if (idx === chosen) return;
  const button = swatches[idx],
    scene = button.dataset.wall;
  stage.setAttribute('aria-busy', 'true');
  let img;
  try {
    if (idx) img = await loadImage('assets/' + scene + '.webp', '');
  } catch {
    if (id === sceneRequest) {
      desired = chosen;
      failed();
      stage.removeAttribute('aria-busy');
    }
    return;
  }
  if (id !== sceneRequest) return;
  const old = $('.paper.current');
  $$('.screen .outgoing').forEach((el) => el.remove());
  old.classList.remove('current');
  if (img) {
    img.className = 'paper current ' + scene;
    screenFace.insertBefore(img, reflection);
  } else $('.paper.aurora').classList.add('current');
  if (!img) screenFace.classList.remove('covered');
  if (chosen) {
    old.classList.add('outgoing');
    const out = play(old, [{ opacity: 1 }, { opacity: 0 }], 400);
    const clean = () => old.remove();
    if (out) out.finished.then(clean, clean);
    else clean();
  } else {
    const entering = play(
      img,
      [
        { opacity: 0, transform: 'scale(1.045)' },
        { opacity: 1, transform: 'none' },
      ],
      410,
    );
    const cover = () => {
      if (root.dataset.scene !== 'aurora') screenFace.classList.add('covered');
    };
    if (entering) entering.finished.then(cover, cover);
    else screenFace.classList.add('covered');
  }
  $('main .notice').textContent = '';
  root.dataset.scene = scene;
  chosen = idx;
  mark(swatches, idx);
  $('.wall-name').textContent = button.title;
  device.setAttribute(
    'aria-label',
    idx
      ? 'Vyu on Android with the ' + button.title + ' theme'
      : 'Illustrative home screen with a northern lights wallpaper',
  );
  stage.removeAttribute('aria-busy');
  clock();
}
swatches.forEach((button, i) => button.addEventListener('click', () => wallpaper(i)));
keys($('.swatches'), swatches, wallpaper);
swipe(device, (dir) => wallpaper((desired + dir + swatches.length) % swatches.length));

const shots = $$('[data-shot]');
const shotFrame = $('.shot-frame');
const featureAlts = [
  'Organize Home with suggested folders',
  'Quick search results',
  'App Library grouped by category',
  'Customize showing theme and glass controls',
];
let shotId = 0,
  shotTarget = 0,
  shotRequest = 0;
function describe(index) {
  $('.feature-note').textContent = $('span', shots[index]).textContent;
}
describe(0);
async function feature(idx) {
  const id = ++shotRequest;
  shotTarget = idx;
  if (shotId === idx && $('img', shotFrame).naturalWidth) {
    shotFrame.removeAttribute('aria-busy');
    return;
  }
  shotFrame.setAttribute('aria-busy', 'true');
  try {
    const img = await loadImage('assets/' + shots[idx].dataset.shot + '.webp', featureAlts[idx] + ' in Vyu');
    if (id !== shotRequest) return;
    swap(shotFrame, img, idx > shotId ? 1 : -1);
    mark(shots, idx);
    describe(idx);
    play(
      $('.feature-note'),
      [
        { opacity: 0.45, transform: 'translateY(4px)' },
        { opacity: 1, transform: 'none' },
      ],
      270,
    );
    shotId = idx;
  } catch {
    if (id === shotRequest) {
      shotTarget = shotId;
      failed();
    }
  } finally {
    if (id === shotRequest) shotFrame.removeAttribute('aria-busy');
  }
}
shots.forEach((b, i) => b.addEventListener('click', () => feature(i)));
keys($('.tabs'), shots, feature);
swipe(shotFrame, (d) => feature((shotTarget + d + shots.length) % shots.length));

const views = $$('[data-view]');
const looks = $('.looks');
const originalAlts = themeItems.map((theme) => $('img', theme).alt);
const asset = (i, art) => 'assets/' + (art ? 'art_' : '') + themeItems[i].dataset.look + '.webp';
const alt = (i, art) => (art ? $('small', themeItems[i]).textContent + ' wallpaper' : originalAlts[i]);
let artOnly = false,
  loaded = false,
  viewRequest = 0;
async function showView(view) {
  const id = ++viewRequest;
  const art = view === 1;
  if (loaded && artOnly === art) {
    looks.removeAttribute('aria-busy');
    return;
  }
  looks.setAttribute('aria-busy', 'true');
  try {
    const images = await Promise.all(themeItems.map((_, i) => loadImage(asset(i, art), alt(i, art))));
    if (id !== viewRequest) return;
    images.forEach((img, i) => swap($('.print', themeItems[i]), img, 0, loaded ? i * 35 : 0));
    mark(views, view);
    artOnly = art;
    loaded = true;
  } catch {
    if (id === viewRequest) failed();
  } finally {
    if (id === viewRequest) looks.removeAttribute('aria-busy');
  }
}
onApproach(
  looks,
  () => {
    if (!viewRequest) showView(0);
  },
  '160px 0px',
);
views.forEach((button, i) => button.addEventListener('click', () => showView(i)));
keys($('.views'), views, showView);

// A separate comparison in the enlarged view never changes the grid behind it.
const galleryFrame = $('.gallery-frame');
const compare = $('.compare');
let targetTheme = 0,
  detailArt = false,
  desiredArt = false,
  detailRequest = 0;
function caption(index, art) {
  const theme = themeItems[index];
  const name = $('span', theme).textContent;
  const link = $('.save-art');
  link.href = asset(index, true);
  link.download = 'Vyu-' + name + '.webp';
  $('#gallery-title').textContent = name;
  compare.textContent = art ? 'Home screen' : 'Wallpaper';
  compare.setAttribute('aria-label', art ? 'Show home screen' : 'Show wallpaper');
  currentTheme = index;
  detailArt = art;
}
async function choose(index, art, dir = 0) {
  const id = ++detailRequest;
  targetTheme = index;
  desiredArt = art;
  galleryFrame.setAttribute('aria-busy', 'true');
  try {
    const img = await loadImage(asset(index, art), alt(index, art));
    if (id !== detailRequest) return;
    swap(galleryFrame, img, dir);
    caption(index, art);
  } catch {
    if (id === detailRequest) {
      targetTheme = currentTheme;
      desiredArt = detailArt;
      failed();
    }
  } finally {
    if (id === detailRequest) galleryFrame.removeAttribute('aria-busy');
  }
}
function stepGallery(dir) {
  choose((targetTheme + dir + themeItems.length) % themeItems.length, desiredArt, dir);
}
themeItems.forEach((item, i) =>
  item.addEventListener('click', () => {
    const image = $('img', item).cloneNode();
    image.draggable = false;
    galleryFrame.replaceChildren(image);
    caption(i, artOnly);
    targetTheme = i;
    desiredArt = artOnly;
    openPanel('gallery', item);
    if (!loaded) choose(i, artOnly);
  }),
);
$$('[data-step]').forEach((b) => b.addEventListener('click', () => stepGallery(Number(b.dataset.step))));
compare.addEventListener('click', () => choose(targetTheme, !desiredArt));
swipe(galleryFrame, stepGallery);

// Chromium may consume the next tap as a fling stop just after a horizontal swipe.
// For a short tap on the local preview controls, replace only the synthetic mouse
// sequence. The link, pinch zoom, keyboard and assistive activation stay native.
const controls = $('.gallery-actions');
let tap;
controls.addEventListener(
  'touchstart',
  (e) => {
    tap = e.touches.length === 1 && e.target.closest('button') ? e.touches[0] : null;
  },
  { passive: true },
);
controls.addEventListener(
  'touchcancel',
  () => {
    tap = null;
  },
  { passive: true },
);
controls.addEventListener(
  'touchend',
  (e) => {
    const from = tap,
      to = e.changedTouches[0];
    tap = null;
    if (!from || !to || e.touches.length || !e.cancelable || from.identifier !== to.identifier) return;
    if (Math.hypot(from.clientX - to.clientX, from.clientY - to.clientY) > 10) return;
    e.preventDefault();
    e.target.closest('button').click();
  },
  { passive: false },
);

function openPanel(id, button) {
  menu(false);
  const previous = $('dialog[open]');
  if (previous) previous.close();
  else opener = button;
  const panel = $('#' + id);
  panel.showModal();
  panel.scrollTop = 0;
  if (id === 'permissions') $('.permissions-copy').scrollTop = 0;
  sleepIfHidden();
  if (id === 'demo') {
    if (video.error) video.load();
    video.play().catch(() => {
      /* Native play controls remain available. */
    });
  }
}
video.addEventListener('error', () => ($('.playback-error').hidden = false));
video.addEventListener('playing', () => ($('.playback-error').hidden = true));
$$('[data-open]').forEach((button) =>
  button.addEventListener('click', () => openPanel(button.dataset.open, button)),
);
for (const panel of $$('dialog')) {
  $('.close', panel).addEventListener('click', () => panel.close());
  let backdropPress = false;
  function outside(e) {
    if (e.target !== panel) return false;
    const box = panel.getBoundingClientRect();
    return e.clientX < box.left || e.clientX > box.right || e.clientY < box.top || e.clientY > box.bottom;
  }
  panel.addEventListener('pointerdown', (e) => {
    backdropPress = outside(e);
  });
  panel.addEventListener('click', (e) => {
    if (backdropPress && outside(e)) panel.close();
  });
  panel.addEventListener('close', () => {
    if (panel.open) return;
    if (panel.id === 'demo') {
      video.pause();
      if (video.readyState) video.currentTime = 0;
    }
    if (panel === gallery) {
      detailRequest++;
      galleryFrame.removeAttribute('aria-busy');
      galleryFrame.replaceChildren();
      $('.notice', gallery).textContent = '';
    }
    if (!$('dialog[open]')) {
      opener?.focus({ preventScroll: true });
      opener = null;
    }
    sleepIfHidden();
  });
}
