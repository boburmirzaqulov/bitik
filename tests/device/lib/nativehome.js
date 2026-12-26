'use strict';
/* The native home page and Settings (PhoneHome.kt) as the emulator tests see them, and the old home page, the web one, which HomeLook.kt keeps for one more
   version: whoever chooses it in Diagnostika has the file no_backup/home.old. No other app can write it: the emulator's root does it here. */
const assert = require('node:assert/strict');
const d = require('./device');
const { PKG, MAIN, sh } = d;
const DATA = `/data/data/${PKG}`;

/** After d.reset() and before the first start: the app must find what a phone has after an installation, plus this one file. */
function oldHome() {
  if (!d.isEmulator()) throw new Error('only an emulator has a root that may write into the data of the app');
  const uid = sh(`su 0 stat -c %u ${DATA}`).trim(), label = (sh(`su 0 ls -Zd ${DATA}`).match(/u:object_r:[\w:,]+/) || [])[0];
  assert.ok(/^\d+$/.test(uid) && label, `the owner and the label of ${DATA}: ${uid} ${label}`);
  sh(`su 0 sh -c 'mkdir -p ${DATA}/no_backup && touch ${DATA}/no_backup/home.old && chown -R ${uid}:${uid} ${DATA}/no_backup && chcon -R ${label} ${DATA}/no_backup'`);
}

/** Screens and steps; [locale]: the phone's, or a tag of the language that was chosen in the app. The home pages and Settings have the same words, the old ones too. */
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
  return { ui, isAsking, isHome, isSettings, tapOn, enter, diagnosis };
}

module.exports = { oldHome, pages };
