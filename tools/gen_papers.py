# Makes Papers.java (phone) and core/papers.js (PC) from papers.json, so both apps have the same newspapers.
import json, sys, os
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
P = json.load(open(os.path.join(root, 'papers.json')))
def js(s): return json.dumps(s, ensure_ascii=False)
lines = []
for p in P:
    secs = ', '.join('{' + js(a) + ', ' + js(b) + '}' for a, b in p['sections'])
    col = '0xFF' + p['color'].lstrip('#').upper()
    lines.append(f'        new Paper({js(p["id"])}, {js(p["name"])}, {js(p["short"])}, {js(p["cc"])}, {js(p["domain"])}, {col}, {"true" if p["on"] else "false"}, new String[][]{{{secs}}}),')
java = '''package com.shivarghya.worldnewspaper;

/** Every newspaper the app can bring in (made from papers.json by tools/gen_papers.py - edit that file, not this one). */
final class Papers {
    private Papers() {}

    static final class Paper {
        final String id, name, shortName, country, domain;
        final int color;
        final boolean on;
        /** {section name, the paper's own feed for that section} */
        final String[][] sections;

        Paper(String id, String name, String shortName, String country, String domain, int color, boolean on, String[][] sections) {
            this.id = id; this.name = name; this.shortName = shortName; this.country = country;
            this.domain = domain; this.color = color; this.on = on; this.sections = sections;
        }
    }

    static final Paper[] ALL = {
''' + '\n'.join(lines) + '''
    };

    static Paper get(String id) {
        for (Paper p : ALL) if (p.id.equals(id)) return p;
        return null;
    }

    static String[] ids() {
        String[] out = new String[ALL.length];
        for (int i = 0; i < ALL.length; i++) out[i] = ALL[i].id;
        return out;
    }

    /** The country's flag, e.g. "IN" -> 🇮🇳 */
    static String flag(String cc) {
        if (cc == null || cc.length() != 2) return "\\uD83D\\uDCF0";
        int a = 0x1F1E6 + (Character.toUpperCase(cc.charAt(0)) - 'A');
        int b = 0x1F1E6 + (Character.toUpperCase(cc.charAt(1)) - 'A');
        return new String(Character.toChars(a)) + new String(Character.toChars(b));
    }

    static String countryName(String cc) {
        return new java.util.Locale("", cc).getDisplayCountry(java.util.Locale.ENGLISH);
    }
}
'''
open(os.path.join(root, 'app/src/main/java/com/shivarghya/worldnewspaper/Papers.java'), 'w').write(java)
out = [{k: p[k] for k in ('id', 'name', 'short', 'cc', 'domain', 'color', 'on', 'sections')} for p in P]
jsfile = '''\'use strict\';
/** Every newspaper the app can bring in (made from papers.json by tools/gen_papers.py - edit that file, not this one). */
const PAPERS = ''' + json.dumps(out, ensure_ascii=False, indent=1) + ''';

function paper(id) { return PAPERS.find((p) => p.id === id) || null; }

function flag(cc) {
  if (!cc || cc.length !== 2) return '\\u{1F4F0}';
  const A = 0x1F1E6;
  return String.fromCodePoint(A + cc.toUpperCase().charCodeAt(0) - 65, A + cc.toUpperCase().charCodeAt(1) - 65);
}

module.exports = { PAPERS, paper, flag };
'''
open(os.path.join(root, 'desktop/core/papers.js'), 'w').write(jsfile)
print(len(P), 'papers')
