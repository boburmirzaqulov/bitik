'use strict';
/* The native home page is off (HomeLook.kt) until the file no_backup/home.native is there. Nothing in the app writes it yet, and no other app can:
   the emulator's root does it here. */
const assert = require('node:assert/strict');
const d = require('./device');
const { PKG, MAIN, sh } = d;
const DATA = `/data/data/${PKG}`;

/** After d.reset() and before the first start: the app must find what a phone has after an installation, plus this one file. */
function turnOn() {
  if (!d.isEmulator()) throw new Error('only an emulator has a root that may write into the data of the app');
  const uid = sh(`su 0 stat -c %u ${DATA}`).trim(), label = (sh(`su 0 ls -Zd ${DATA}`).match(/u:object_r:[\w:,]+/) || [])[0];
  assert.ok(/^\d+$/.test(uid) && label, `the owner and the label of ${DATA}: ${uid} ${label}`);
  sh(`su 0 sh -c 'mkdir -p ${DATA}/no_backup && touch ${DATA}/no_backup/home.native && chown -R ${uid}:${uid} ${DATA}/no_backup && chcon -R ${label} ${DATA}/no_backup'`);
}

/** Screens and steps; [locale]: the phone's. */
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
  /** The first start: the question about the language, answered with what is chosen already. */
  const enter = async () => {
    d.launch(MAIN);
    await tapOn('the question about the language', ui('Davom etiş'), isAsking);
    const s = await d.waitScreen('the native home page', isHome);
    assert.ok(d.appNotes().includes('home: native'), 'it is the native one: ' + JSON.stringify(d.appNotes()));
    return s;
  };
  return { ui, isAsking, isHome, isSettings, tapOn, enter };
}

module.exports = { turnOn, pages };
