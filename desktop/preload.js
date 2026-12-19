'use strict';
/** The only bridge between the screen and the app: a small fixed list of calls. */
const { contextBridge, ipcRenderer } = require('electron');

const NAMES = ['init', 'list', 'days', 'star', 'remove', 'collect', 'settings', 'setSetting', 'testKey', 'testMeaningKey', 'exportAll',
  'words', 'wordsFor', 'addWord', 'updateWord', 'deleteWord', 'one', 'suggestMeaning', 'googleMeaning', 'checkGrammar', 'syncNow',
  'restore', 'deleteForever', 'deleted', 'anyOne', 'exportPdf', 'removeNews', 'fillWord', 'emptyBin', 'trashNews', 'rereadStory', 'fullscreen', 'findMedia', 'picture', 'cleanPics', 'research', 'findDay', 'saveDay', 'forgetDay', 'transcribe', 'capture'];
const KN = {};
for (const n of NAMES) KN[n] = (...args) => ipcRenderer.invoke('kn', n, args);
KN.on = (ch, fn) => {
  if (!['busy', 'status', 'reload', 'toast', 'synced', 'research', 'dayfind', 'progress'].includes(ch)) return;
  ipcRenderer.on(ch, (e, data) => fn(data));
};
contextBridge.exposeInMainWorld('KN', KN);
