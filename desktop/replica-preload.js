'use strict';
/** The hidden window that makes a replica: it may only fetch through the app and hand pages back. */
const { contextBridge, ipcRenderer } = require('electron');
const call = (n) => (...args) => ipcRenderer.invoke('rep', n, args);
contextBridge.exposeInMainWorld('RH', { job: call('job'), get: call('get'), image: call('image'), page: call('page'), progress: call('progress'), done: call('done') });
