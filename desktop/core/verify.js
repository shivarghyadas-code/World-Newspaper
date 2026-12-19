'use strict';
/**
 * Tests that a story is genuine news before it is saved (same rules as the phone app):
 * trusted / official sources, two outlets for incidents, sports and my topics, and no warning signs.
 */
const T = require('./topics');
const UNKNOWN = 0, TRUSTED = 1, OFFICIAL = 2;
const OFFICIAL_NAMES = ["nasa", "isro", "esa", "european space agency", "pib", "press information bureau", "imd", "india meteorological", "ndma", "drdo", "icmr", "csir", "who", "world health organization", "noaa", "usgs", "jaxa", "olympics.com", "icc", "fifa", "bcci"];
const TRUSTED_NAMES = ["the hindu", "hindu businessline", "indian express", "new indian express", "hindustan times", "times of india", "ndtv", "india today", "the telegraph", "telegraph india", "deccan herald", "deccan chronicle", "the tribune", "tribune india", "news18", "livemint", "mint", "business standard", "the print", "theprint", "scroll", "firstpost", "economic times", "the statesman", "anandabazar", "dd news", "all india radio", "akashvani", "pti", "press trust of india", "ani", "ians", "wion", "down to earth", "frontline", "outlook", "onmanorama", "the quint", "millennium post", "sangbad pratidin", "abp", "zee news", "the federal", "moneycontrol", "the week", "mathrubhumi", "manorama", "the new indian express", "republic world", "news9", "times now", "aaj tak", "reuters", "associated press", "ap news", "bbc", "cnn", "the guardian", "new york times", "washington post", "al jazeera", "bloomberg", "the independent", "sky news", "abc news", "npr", "cbs news", "nbc news", "the economist", "financial times", "afp", "dw", "france 24", "nature", "science", "scientific american", "new scientist", "national geographic", "space.com", "sciencedaily", "phys.org", "techxplore", "medicalxpress", "live science", "smithsonian", "ars technica", "wired", "mit technology review", "the verge", "spaceflight now", "universe today", "sky & telescope", "eos", "the conversation", "science alert", "sciencealert", "popular science", "espn", "espncricinfo", "cricbuzz", "sportstar", "sky sports", "goal.com", "olympics", "cricket.com.au", "wisden", "the athletic", "khel now"];
const EXACT_ONLY = new Set(["nature", "science", "mint", "scroll", "outlook", "eos", "frontline", "olympics", "ani", "abp", "the week", "the federal", "wired", "dw", "npr", "afp", "the conversation", "who", "esa", "icc", "imd", "pib", "the print", "the quint", "the hindu", "bbc", "cnn", "pti", "ians", "nasa", "isro"]);
const ALWAYS_CONTAINS = new Set(['bbc', 'cnn', 'pti', 'ians', 'nasa', 'isro', 'the hindu', 'pib', 'imd']);

function matches(plain, spaced, name) {
  if (plain === name) return true;
  if (EXACT_ONLY.has(name) && !ALWAYS_CONTAINS.has(name)) return false;
  return spaced.includes(' ' + name + ' ') || plain.startsWith(name);
}

function trust(source) {
  const plain = String(source || '').toLowerCase().replace(/[^a-z0-9.&]+/g, ' ').trim();
  const spaced = ' ' + plain + ' ';
  if (OFFICIAL_NAMES.some((n) => matches(plain, spaced, n))) return OFFICIAL;
  if (TRUSTED_NAMES.some((n) => matches(plain, spaced, n))) return TRUSTED;
  return UNKNOWN;
}

const RED_FLAGS = /\b(viral|fake|hoax|rumou?rs?|fact[- ]?check\w*|misleading|debunk\w*|conspiracy|shocking|you won'?t believe|miracle|whatsapp forward|unverified|doomsday|end of the world|psychic|prophec\w*|baba vanga|nostradamus|alien spaceship|ufo sighting|satire|parody|april fool)\b|!{2,}|\?{2,}/i;
const redFlag = (text) => !!text && RED_FLAGS.test(text);
const needsTwo = (topic) => topic === T.INCIDENT || topic === T.SPORTS || topic === T.MINE;
const list = (s) => (s.length <= 3 ? s.join(', ') : s.slice(0, 3).join(', ') + ' and ' + (s.length - 3) + ' more');

function check(topic, sources) {
  const uniq = [...new Set(sources.map((s) => String(s || '').trim()).filter(Boolean))];
  const official = uniq.filter((s) => trust(s) === OFFICIAL);
  const trusted = uniq.filter((s) => trust(s) === TRUSTED);
  if (official.length) return 'Official source: ' + list(official) + (uniq.length > 1 ? ' \u2022 ' + uniq.length + ' reports' : '');
  if (needsTwo(topic)) {
    if (trusted.length >= 2 || (trusted.length === 1 && uniq.length >= 2)) return 'Reported by ' + list(uniq);
    return null;
  }
  if (trusted.length) return (uniq.length > 1 ? 'Reported by ' : 'Trusted source: ') + list(uniq);
  return null;
}

module.exports = { trust, redFlag, check, UNKNOWN, TRUSTED, OFFICIAL };
