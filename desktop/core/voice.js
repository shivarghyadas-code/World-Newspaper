'use strict';
/**
 * The PC app's own voice typing. The window records a few seconds of speech (16 kHz mono WAV); this turns it into
 * text: with Gemini (best, also understands Bengali/Hindi and gives English) or, without a key, with Windows' own
 * offline speech recognition (English).
 */
const fs = require('fs');
const os = require('os');
const path = require('path');
const { execFile } = require('child_process');
const G = require('./gemini');

/** Windows' built-in speech recognizer (System.Speech), reading the recorded WAV file. */
function windowsSpeech(wavPath) {
  const ps = `
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
Add-Type -AssemblyName System.Speech
$recs = [System.Speech.Recognition.SpeechRecognitionEngine]::InstalledRecognizers()
$pick = $recs | Where-Object { $_.Culture.Name -eq 'en-IN' } | Select-Object -First 1
if (-not $pick) { $pick = $recs | Where-Object { $_.Culture.Name -like 'en-*' } | Select-Object -First 1 }
if (-not $pick) { $pick = $recs | Select-Object -First 1 }
if (-not $pick) { Write-Output '__NO_RECOGNIZER__'; exit 0 }
$r = New-Object System.Speech.Recognition.SpeechRecognitionEngine($pick)
$r.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
$r.SetInputToWaveFile($env:KN_WAV)
$parts = @()
while ($true) { $res = $r.Recognize(); if ($null -eq $res) { break }; $parts += $res.Text }
$r.Dispose()
Write-Output ($parts -join ' ')
`;
  return new Promise((resolve, reject) => {
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', ps],
      { env: Object.assign({}, process.env, { KN_WAV: wavPath }), windowsHide: true, timeout: 60000, maxBuffer: 1 << 20 },
      (err, stdout) => {
        if (err) { reject(new Error('Windows speech recognition did not work on this PC.')); return; }
        const t = String(stdout || '').trim();
        if (t === '__NO_RECOGNIZER__') {
          reject(new Error('Windows speech recognition is not installed. Add a Gemini key in Settings, or add English speech in Windows Settings \u2192 Time & language \u2192 Speech.'));
          return;
        }
        resolve(t);
      });
  });
}

/** @returns {Promise<{text: string, by: string}>} */
async function transcribe(store, wavBase64) {
  const key = (store.get('gemini_key') || '').trim();
  if (key) {
    try {
      const text = await G.transcribe(key, store.get('model'), wavBase64);
      return { text, by: 'Gemini' };
    } catch (e) {
      if (process.platform !== 'win32') throw e;
      // Gemini busy or offline: try Windows' own recognizer
    }
  }
  if (process.platform !== 'win32') throw new Error('Voice typing needs a Gemini key on this computer.');
  const file = path.join(os.tmpdir(), 'kn-voice-' + Date.now() + '.wav');
  fs.writeFileSync(file, Buffer.from(wavBase64, 'base64'));
  try {
    return { text: await windowsSpeech(file), by: 'Windows' };
  } finally {
    try { fs.unlinkSync(file); } catch (e) { /* ignore */ }
  }
}

module.exports = { transcribe };
