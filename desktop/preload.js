'use strict';
/** The only bridge between the screen and the app: a small fixed list of calls. */
const { contextBridge, ipcRenderer } = require('electron');
const NAMES = ['init', 'setSetting', 'remember', 'issue', 'page', 'bring', 'have', 'savedMb', 'deleteSaved', 'cleanup', 'makeReplica', 'remakeReplica', 'savePdf', 'library', 'cover', 'deleteIssue', 'stories', 'toggleStory', 'storyList', 'storyPart', 'deleteStory'];
const EP = {};
for (const n of NAMES) EP[n] = (...args) => ipcRenderer.invoke('ep', n, args);
EP.onProgress = (fn) => ipcRenderer.on('replica-progress', (e, d) => fn(d));
contextBridge.exposeInMainWorld('EP', EP);
