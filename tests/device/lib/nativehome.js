'use strict';
/* The native home page and Settings (PhoneHome.kt) as the emulator tests see them. */
const assert = require('node:assert/strict');
const d = require('./device');
const { PKG, MAIN, sh } = d;
const DATA = `/data/data/${PKG}`;

/** After d.reset() and before the first start: the app finds what 3.14 left with whoever had chosen its old home page. No other app can write there: the emulator's
 *  root does it here. */
function markOldHome() {
  if (!d.isEmulator()) throw new Error('only an emulator has a root that may write into the data of the app');
  const uid = sh(`su 0 stat -c %u ${DATA}`).trim(), label = (sh(`su 0 ls -Zd ${DATA}`).match(/u:object_r:[\w:,]+/) || [])[0];
  assert.ok(/^\d+$/.test(uid) && label, `the owner and the label of ${DATA}: ${uid} ${label}`);
  sh(`su 0 sh -c 'mkdir -p ${DATA}/no_backup && touch ${MARKS.map(m => `${DATA}/no_backup/${m}`).join(' ')} && chown -R ${uid}:${uid} ${DATA}/no_backup && chcon -R ${label} ${DATA}/no_backup'`);
  assert.deepEqual(marks(), MARKS);
}
const MARKS = ['home.failed', 'home.old', 'page.runs'];
/** Which of its files are there. */
const marks = () => sh(`su 0 ls ${DATA}/no_backup`, { allowFail: true }).split(/\s+/).filter(f => MARKS.includes(f)).sort();

/** Screens and steps; [locale]: the phone's, or a tag of the language that was chosen in the app. */
function pages(locale) {
  const ui = uz => d.ui(uz, locale);
  const isAsking = s => s.has(ui('Ilova tili')) && s.has(ui('Davom etiş'));
  const isHome = s => s.has(ui('Fayl oçiş')) && s.has(ui('Sozlamalar'));
  const isSettings = s => s.has({ contains: ui('Ilova tili') }) && s.has(ui('Diagnostika')) && !s.has(ui('Fayl oçiş'));
  /** Taps what has this label, once it can be hit and [ready] holds. */
  const tapOn = async (what, label, ready = () => true) => {
    const s = await d.waitScreen(what, s => s.onScreen(s.find(label)) && ready(s));
    d.tap(s, s.find(label));
    return s;
  };
  /** From the icon to the home page. At the first start of a new user the question about the language comes before it, answered with what is chosen already. */
  const enter = async () => {
    d.launch(MAIN);
    const s = await d.waitScreen('the home page, or the question about the language', s => isHome(s) || (isAsking(s) && s.onScreen(s.find(ui('Davom etiş')))));
    if (isHome(s)) return s;
    d.tap(s, s.find(ui('Davom etiş')));
    return d.waitScreen('the home page after the question', isHome);
  };
  /** From the home page into the Diagnostika sheet; answers its screen. */
  const diagnosis = async () => {
    await tapOn('the home page', ui('Sozlamalar'), isHome);
    await tapOn('Settings', ui('Diagnostika'), isSettings);
    return d.waitScreen('the diagnostics', s => s.has({ contains: '(API ' }));
  };
  /** Diagnostika compares the store with its two files. The sentence that they hold the same is there only when nothing differs, and then it has one number for each kind; with the
   *  other one, or none, this fails. Answers { f: favourites, r: recent files, p: reading positions, o: others }. The home page is in front before and after. */
  const inStep = async () => {
    const sentence = ui('Maʼlumotlar nusxasi mos: tanlanganlar {f}, sönggi fayllar {r}, öqiş joylari {p}, boşqalar {o}'), kinds = [];
    const re = new RegExp('^' + sentence.split(/(\{\w\})/).map(x => /^\{\w\}$/.test(x) ? (kinds.push(x[1]), '(\\d+)') : x.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('') + '$');
    const line = s => s.nodes.map(n => (n.text || n.desc).trim().match(re)).find(Boolean);
    await diagnosis();
    const m = line(await d.waitScreen('Diagnostika to say that the copy of the data is in step', line));
    d.back(); await d.waitScreen('Settings without the sheet', s => isSettings(s) && !line(s) && !s.has({ contains: '(API ' }));
    d.back(); await d.waitScreen('the home page after Diagnostika', isHome);
    return Object.fromEntries(m.slice(1).map((n, i) => [kinds[i], +n]));
  };
  /** In Settings: the menu of languages opens under its row, and Back closes it. It is a window of its own, over the phone's bars too, while the page stands
   *  between them: counted from the wrong one of the two it is as much too high as the status bar is. */
  const languageMenu = async () => {
    const row = await tapOn('Settings', { contains: ui('Ilova tili') }, isSettings), under = row.find({ contains: ui('Ilova tili') }).bounds[3];
    const first = s => s.find('Özbekça'), isMenu = s => first(s) && s.has('English');
    const top = first(await d.waitScreen('the menu of languages', isMenu)).bounds[1];
    assert.ok(top >= under && top < under + 60 * d.density(), `the first language at ${top}, the row ends at ${under}`);
    d.back();
    await d.waitScreen('Settings without the menu', s => isSettings(s) && !isMenu(s));
  };
  /* "Yozuv kattaligi". With large text the end of Settings is below the screen, so [isSettings] does not know the page then. A row of the menu is the lowest of what
     has its words: the row of Settings above it says the size that is chosen now, and the phone may hand that over as a text of its own. */
  const isSizes = s => s.has('115%') && s.has('175%');
  const isTop = s => s.has({ contains: ui('Ilova tili') }) && s.has({ contains: ui('Yozuv kattaligi') }) && s.has(ui('Sozlamalar')) && !s.has(ui('Fayl oçiş')) && !isSizes(s);
  /** From the top of Settings: [label] ("130%", or "Telefondagidek") is chosen without scrolling for the row; the menu is still there afterwards, and Back closes it.
   *  Answers how high the title of Settings is then, in device px. */
  const chooseText = async label => {
    await tapOn('the top of Settings', { contains: ui('Yozuv kattaligi') }, isTop);
    const words = label.endsWith('%') ? label : ui(label);          // a per cent is no word of the dictionary
    const row = s => s.nodes.filter(n => n.pkg === PKG && (n.text || n.desc).trim().startsWith(words)).sort((a, b) => b.bounds[1] - a.bounds[1])[0];
    const s = await d.waitScreen('the menu of text sizes', s => isSizes(s) && s.onScreen(row(s)));
    d.tap(s, row(s));
    await d.sleep(1000);
    await d.waitScreen('the menu of text sizes, still open', isSizes);
    d.back();
    return titleOfSettings();
  };
  const titleOfSettings = async () => { const [, top, , bottom] = (await d.waitScreen('Settings without the menu', isTop)).find(ui('Sozlamalar')).bounds; return bottom - top; };
  return { ui, isAsking, isHome, isSettings, tapOn, enter, diagnosis, inStep, languageMenu, chooseText, titleOfSettings };
}

module.exports = { markOldHome, marks, pages };
