package com.shivarghya.worldnewspaper;

import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds two things in a news page (same rules as the PC app's media.js):
 * - the mathematical form of a law or formula that the article itself prints (MathML, LaTeX/MathJax, formula
 * pictures with their text, or a plain "E = mc²" in a sentence), made readable;
 * - the article's own pictures (main photo and photos inside the story) with captions, without logos, icons,
 * authors' faces or adverts.
 * Stored as one item per line, "formula\tsentence" and "url\tcaption"; "-" means "looked, found nothing".
 */
final class Media {
    private Media() {}

    static final int MAX_MATH = 6;
    static final int MAX_PICS = 5;
    static final String NONE = "-";

    static final class Found {
        final List<String[]> math = new ArrayList<>();
        final List<String[]> pics = new ArrayList<>();
    }

    static Found find(String html, String base) {
        Found f = new Found();
        if (html == null || html.isEmpty()) return f;
        try {
            f.math.addAll(findMath(html));
        } catch (RuntimeException | StackOverflowError ignored) {
            // a strange page: no formulas
        }
        try {
            f.pics.addAll(findPics(html, base));
        } catch (RuntimeException ignored) {
            // no pictures
        }
        return f;
    }

    /** [a, b] pairs -> "a\tb\na\tb"; nothing -> "-". */
    static String join(List<String[]> items) {
        if (items.isEmpty()) return NONE;
        StringBuilder sb = new StringBuilder();
        for (String[] it : items) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(flat(it[0])).append('\t').append(flat(it[1]));
        }
        return sb.toString();
    }

    static List<String[]> split(String s) {
        List<String[]> out = new ArrayList<>();
        if (s == null || s.isEmpty() || s.equals(NONE)) return out;
        for (String line : s.split("\n")) {
            if (line.trim().isEmpty()) continue;
            int t = line.indexOf('\t');
            out.add(t < 0 ? new String[]{line, ""} : new String[]{line.substring(0, t), line.substring(t + 1)});
        }
        return out;
    }

    private static String flat(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    // ================================================================== formulas

    private static final Map<Integer, String> SUP = new HashMap<>();
    private static final Map<Integer, String> SUB = new HashMap<>();
    private static final Map<String, String> SYM = new HashMap<>();

    static {
        String supK = "0123456789+-\u2212=()niabcdefghjklmoprstuvwxyz ";
        String[] supV = {"⁰", "¹", "²", "³", "⁴", "⁵", "⁶", "⁷", "⁸", "⁹", "⁺", "⁻", "⁻", "⁼", "⁽", "⁾", "ⁿ", "ⁱ", "ᵃ", "ᵇ",
                "ᶜ", "ᵈ", "ᵉ", "ᶠ", "ᵍ", "ʰ", "ʲ", "ᵏ", "ˡ", "ᵐ", "ᵒ", "ᵖ", "ʳ", "ˢ", "ᵗ", "ᵘ", "ᵛ", "ʷ", "ˣ", "ʸ", "ᶻ", ""};
        for (int i = 0; i < supK.length(); i++) SUP.put((int) supK.charAt(i), supV[i]);
        String subK = "0123456789+-\u2212=()aeoxhklmnpstijruv ";
        String[] subV = {"₀", "₁", "₂", "₃", "₄", "₅", "₆", "₇", "₈", "₉", "₊", "₋", "₋", "₌", "₍", "₎", "ₐ", "ₑ", "ₒ", "ₓ",
                "ₕ", "ₖ", "ₗ", "ₘ", "ₙ", "ₚ", "ₛ", "ₜ", "ᵢ", "ⱼ", "ᵣ", "ᵤ", "ᵥ", ""};
        for (int i = 0; i < subK.length(); i++) SUB.put((int) subK.charAt(i), subV[i]);
        String[] sym = {"alpha", "α", "beta", "β", "gamma", "γ", "delta", "δ", "epsilon", "ε", "varepsilon", "ε", "zeta", "ζ",
                "eta", "η", "theta", "θ", "vartheta", "ϑ", "iota", "ι", "kappa", "κ", "lambda", "λ", "mu", "μ", "nu", "ν",
                "xi", "ξ", "pi", "π", "rho", "ρ", "sigma", "σ", "tau", "τ", "upsilon", "υ", "phi", "φ", "varphi", "φ",
                "chi", "χ", "psi", "ψ", "omega", "ω", "Gamma", "Γ", "Delta", "Δ", "Theta", "Θ", "Lambda", "Λ", "Xi", "Ξ",
                "Pi", "Π", "Sigma", "Σ", "Phi", "Φ", "Psi", "Ψ", "Omega", "Ω", "cdot", "·", "times", "×", "div", "÷",
                "pm", "±", "mp", "∓", "leq", "≤", "le", "≤", "geq", "≥", "ge", "≥", "neq", "≠", "ne", "≠", "approx", "≈",
                "sim", "∼", "simeq", "≃", "equiv", "≡", "propto", "∝", "infty", "∞", "partial", "∂", "nabla", "∇",
                "hbar", "ħ", "ell", "ℓ", "int", "∫", "iint", "∬", "oint", "∮", "sum", "Σ", "prod", "Π", "to", "→",
                "rightarrow", "→", "Rightarrow", "⇒", "leftarrow", "←", "leftrightarrow", "↔", "rightleftharpoons", "⇌",
                "langle", "⟨", "rangle", "⟩", "degree", "°", "circ", "°", "prime", "′", "ldots", "…", "cdots", "⋯",
                "dots", "…", "in", "∈", "forall", "∀", "exists", "∃", "log", "log", "ln", "ln", "sin", "sin", "cos", "cos",
                "tan", "tan", "exp", "exp", "lim", "lim", "max", "max", "min", "min", "det", "det", "odot", "⊙",
                "oplus", "⊕", "otimes", "⊗", "dagger", "†", "star", "⋆", "ast", "∗", "perp", "⊥", "parallel", "∥",
                "gg", "≫", "ll", "≪", "angle", "∠", "mid", "|", "vert", "|", "Vert", "‖"};
        for (int i = 0; i < sym.length; i += 2) SYM.put(sym[i], sym[i + 1]);
    }

    /** Pattern.replaceAll with a function (Android's Matcher has no replaceAll(Function) on older versions). */
    private static String rep(Pattern p, String s, Function<Matcher, String> fn) {
        Matcher m = p.matcher(s);
        StringBuffer sb = new StringBuffer(s.length() + 16);
        boolean any = false;
        while (m.find()) {
            any = true;
            m.appendReplacement(sb, Matcher.quoteReplacement(fn.apply(m)));
        }
        if (!any) return s;
        m.appendTail(sb);
        return sb.toString();
    }

    private static final Pattern SIMPLE = Pattern.compile("^[\\p{L}\\p{N}.\u2032]+$");

    private static String wrap(String s) {
        s = s.trim();
        if (SIMPLE.matcher(s).matches() || (s.startsWith("(") && s.endsWith(")"))) return s;
        return "(" + s + ")";
    }

    private static String script(String s, Map<Integer, String> map, String mark) {
        String t = s.trim();
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            String r = map.get(cp);
            if (r == null) {
                ok = false;
                break;
            }
            sb.append(r);
            i += Character.charCount(cp);
        }
        if (ok) return sb.toString();
        return mark + (t.codePointCount(0, t.length()) == 1 ? t : "(" + t + ")");
    }

    private static final Pattern P_SIZES = Pattern.compile("\\\\(displaystyle|textstyle|scriptstyle|limits|nolimits|left|right|big|Big|bigg|Bigg)\\b");
    private static final Pattern P_SPACES = Pattern.compile("\\\\[,;:!> ]|\\\\q?quad\\b|~");
    private static final Pattern P_VEC = Pattern.compile("\\\\(?:vec|overrightarrow)\\s*\\{([^{}]*)\\}");
    private static final Pattern P_HAT = Pattern.compile("\\\\hat\\s*\\{([^{}]*)\\}");
    private static final Pattern P_BAR = Pattern.compile("\\\\(?:bar|overline)\\s*\\{([^{}]*)\\}");
    private static final Pattern P_DOT = Pattern.compile("\\\\dot\\s*\\{([^{}]*)\\}");
    private static final Pattern P_CMD = Pattern.compile("\\\\([A-Za-z]+)");
    private static final Pattern P_FONT = Pattern.compile("\\\\(?:mathrm|mathbf|mathit|mathsf|mathcal|boldsymbol|text|textrm|textit|textbf|operatorname|rm|mbox)\\s*\\{([^{}]*)\\}");
    private static final Pattern P_SUPB = Pattern.compile("\\^\\s*\\{([^{}]*)\\}");
    private static final Pattern P_SUBB = Pattern.compile("_\\s*\\{([^{}]*)\\}");
    private static final Pattern P_SUP1 = Pattern.compile("\\^\\s*([^\\s\\\\{}])");
    private static final Pattern P_SUB1 = Pattern.compile("_\\s*([^\\s\\\\{}])");
    private static final Pattern P_FRAC = Pattern.compile("\\\\[dt]?frac\\s*\\{([^{}]*)\\}\\s*\\{([^{}]*)\\}");
    private static final Pattern P_FRAC1 = Pattern.compile("\\\\[dt]?frac\\s*(\\w)\\s*(\\w)");
    private static final Pattern P_ROOTN = Pattern.compile("\\\\sqrt\\s*\\[([^\\]]*)\\]\\s*\\{([^{}]*)\\}");
    private static final Pattern P_ROOT = Pattern.compile("\\\\sqrt\\s*\\{([^{}]*)\\}");
    private static final Pattern P_BRACE = Pattern.compile("\\{([^{}]*)\\}");
    private static final Pattern P_REL = Pattern.compile("\\s*([=<>≤≥≈≠∝→⇒±+×÷])\\s*");
    private static final Pattern P_TIGHT = Pattern.compile("\\s*([·/])\\s*");

    private static String symbol(Matcher m, boolean keepSqrt) {
        String w = m.group(1);
        String r = SYM.get(w);
        if (r == null || (keepSqrt && w.equals("sqrt"))) return m.group();
        return r + (r.matches("[a-z]{2,}") ? " " : "");
    }

    /** LaTeX -> readable text: \frac{G m_1 m_2}{r^2} -> (G m₁ m₂)/r². */
    static String pretty(String tex) {
        String s = " " + tex + " ";
        s = P_SIZES.matcher(s).replaceAll("");
        s = P_SPACES.matcher(s).replaceAll(" ");
        s = P_VEC.matcher(s).replaceAll("$1\u20D7");
        s = P_HAT.matcher(s).replaceAll("$1\u0302");
        s = P_BAR.matcher(s).replaceAll("$1\u0304");
        s = P_DOT.matcher(s).replaceAll("$1\u0307");
        s = rep(P_CMD, s, m -> symbol(m, true));
        for (int k = 0; k < 30; k++) {
            String before = s;
            s = P_FONT.matcher(s).replaceAll("$1");
            s = rep(P_SUPB, s, m -> script(m.group(1), SUP, "^"));
            s = rep(P_SUBB, s, m -> script(m.group(1), SUB, "_"));
            s = rep(P_SUP1, s, m -> script(m.group(1), SUP, "^"));
            s = rep(P_SUB1, s, m -> script(m.group(1), SUB, "_"));
            s = rep(P_FRAC, s, m -> wrap(m.group(1)) + "/" + wrap(m.group(2)));
            s = P_FRAC1.matcher(s).replaceAll("$1/$2");
            s = rep(P_ROOTN, s, m -> script(m.group(1), SUP, "") + "√" + wrap(m.group(2)));
            s = rep(P_ROOT, s, m -> "√" + wrap(m.group(1)));
            if (!s.equals(before)) continue;
            s = P_BRACE.matcher(s).replaceAll("$1");
            if (s.equals(before)) break;
        }
        s = rep(P_CMD, s, m -> symbol(m, false));
        s = s.replace("\\", "");
        s = P_REL.matcher(s).replaceAll(" $1 ");
        s = P_TIGHT.matcher(s).replaceAll("$1");
        s = s.replaceAll("\\(\\s+", "(").replaceAll("\\s+\\)", ")").replaceAll("\\s+([,.;])", "$1");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.startsWith("- ") || s.startsWith("+ ")) s = s.charAt(0) + s.substring(2);
        return s.replaceAll("[,.;:]+$", "");
    }

    // --- MathML -> LaTeX ---
    private static final class Node {
        final String name;
        final String attrs;
        final String text;
        final List<Node> kids = new ArrayList<>();

        Node(String name, String attrs, String text) {
            this.name = name;
            this.attrs = attrs;
            this.text = text;
        }
    }

    private static final Pattern XML = Pattern.compile("<(/?)([A-Za-z][\\w:.-]*)([^>]*?)(/?)>|([^<]+)");

    private static Node parseXml(String src) {
        Node root = new Node("#root", "", null);
        List<Node> stack = new ArrayList<>();
        stack.add(root);
        Matcher m = XML.matcher(src);
        while (m.find()) {
            Node top = stack.get(stack.size() - 1);
            if (m.group(5) != null) {
                top.kids.add(new Node("#text", "", Html.decode(m.group(5))));
                continue;
            }
            String name = m.group(2).replaceFirst("^\\w+:", "").toLowerCase(Locale.ROOT);
            if (!m.group(1).isEmpty()) {
                for (int i = stack.size() - 1; i > 0; i--) {
                    if (stack.get(i).name.equals(name)) {
                        while (stack.size() > i) stack.remove(stack.size() - 1);
                        break;
                    }
                }
                continue;
            }
            Node n = new Node(name, m.group(3), null);
            top.kids.add(n);
            if (m.group(4).isEmpty()) stack.add(n);
        }
        return root;
    }

    private static String mml(Node n) {
        if (n == null) return "";
        if (n.name.equals("#text")) return n.text.trim();
        List<Node> k = new ArrayList<>();
        for (Node x : n.kids) if (!x.name.equals("#text") || !x.text.trim().isEmpty()) k.add(x);
        switch (n.name) {
            case "annotation": case "annotation-xml": case "none": case "mprescripts":
                return "";
            case "semantics":
                return k.isEmpty() ? "" : mml(k.get(0));
            case "mi": case "mn": case "mtext": case "ms": case "mo":
                return all(k, "");
            case "mspace":
                return " ";
            case "msup":
                return g(k, 0) + "^" + g(k, 1);
            case "msub":
                return g(k, 0) + "_" + g(k, 1);
            case "msubsup":
                return g(k, 0) + "_" + g(k, 1) + "^" + g(k, 2);
            case "mfrac":
                return "\\frac" + g(k, 0) + g(k, 1);
            case "msqrt":
                return "\\sqrt{" + all(k, " ") + "}";
            case "mroot":
                return "\\sqrt[" + (k.size() > 1 ? mml(k.get(1)) : "") + "]" + g(k, 0);
            case "mover": case "munder": case "munderover": {
                String base = k.isEmpty() ? "" : mml(k.get(0));
                String over = k.size() > 1 ? mml(k.get(1)) : "";
                return base + (!n.name.equals("munder") && (over.contains("→") || over.contains("\u20D7")) ? "\u20D7" : "");
            }
            case "mfenced": {
                Matcher o = Pattern.compile("open=\"([^\"]*)\"").matcher(n.attrs);
                Matcher c = Pattern.compile("close=\"([^\"]*)\"").matcher(n.attrs);
                return (o.find() ? o.group(1) : "(") + all(k, ", ") + (c.find() ? c.group(1) : ")");
            }
            case "mtable":
                return all(k, "; ");
            default:
                return all(k, " ");
        }
    }

    private static String g(List<Node> k, int i) {
        return "{" + (i < k.size() ? mml(k.get(i)) : "") + "}";
    }

    private static String all(List<Node> k, String sep) {
        StringBuilder sb = new StringBuilder();
        for (Node x : k) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(mml(x));
        }
        return sb.toString();
    }

    private static final Pattern ANNOT = Pattern.compile("(?i)<annotation[^>]*encoding=[\"'](?:application/x-tex|TeX|text/x-latex)[\"'][^>]*>([\\s\\S]*?)</annotation>");
    private static final Pattern ALTTEXT = Pattern.compile("(?i)<math\\b[^>]*\\balttext=[\"']([^\"']+)[\"']");

    private static String fromMathMl(String block) {
        Matcher t = ANNOT.matcher(block);
        if (t.find()) return Html.decode(t.group(1));
        Matcher a = ALTTEXT.matcher(block);
        if (a.find()) return Html.decode(a.group(1));
        return mml(parseXml(block));
    }

    private static String contextBefore(String html, int i) {
        String t = Html.text(html.substring(Math.max(0, i - 900), i)).replaceAll("\\s+", " ").trim();
        String[] parts = t.split("(?<=[.!?])\\s+");
        String c = parts.length > 0 ? parts[parts.length - 1] : "";
        if (c.length() < 25 && parts.length > 1) c = parts[parts.length - 2] + " " + c;
        if (c.length() > 220) c = "\u2026" + c.substring(c.length() - 220);
        return c.replaceAll("[:\\s]+$", "");
    }

    private static final Pattern REL = Pattern.compile("[=∝≈≤≥<>→⇌]|/|[²³⁴ⁿ√∫Σ∂]");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Pattern LONGWORD = Pattern.compile("[A-Za-z]{5,}");
    private static final Pattern FUNCS = Pattern.compile("(?i)sin|cos|tan|log|ln|exp|lim|max|min|det|sinh|cosh|tanh");

    static boolean goodFormula(String f) {
        if (f == null || f.length() < 3 || f.length() > 160) return false;
        if (!REL.matcher(f).find() || !LETTER.matcher(f).find()) return false;
        if (f.contains("http") || f.contains("www.") || f.contains("@")) return false;
        Matcher m = LONGWORD.matcher(f);
        int words = 0;
        while (m.find()) if (!FUNCS.matcher(m.group()).matches()) words++;
        return words < 3;
    }

    private static final Pattern PLAIN = Pattern.compile("(?:^|[\\s(“\"'])((?:[A-Za-zΑ-Ωα-ωΔ][A-Za-z0-9_′'ₐ-ₜ₀-₉²³]{0,3})(?:\\([a-z,\\s]{1,6}\\))?\\s?(?:=|≈|∝)\\s?(?:[A-Za-zΑ-Ωα-ω0-9ΔΣ∂√π²³⁴ⁿ₀-₉^_·×*/+\\-−()\\s.]){2,60})");
    private static final Pattern STOP = Pattern.compile("[a-z]{3,}|at|in|of|is|as|to|by|on|or|an|if|so|we|it|be");
    private static final Pattern POW = Pattern.compile("\\^\\(?([0-9n]+)\\)?");

    private static List<String[]> plainFormulas(String text) {
        List<String[]> out = new ArrayList<>();
        for (String sentence : text.split("(?<=[.!?])\\s+(?=[A-Z“\"])")) {
            if (sentence.length() > 600) continue;
            Matcher m = PLAIN.matcher(sentence);
            while (m.find()) {
                String f = m.group(1).trim().replaceAll("[\\s.,;:]+$", "");
                String[] cut = f.split("\\s+");
                int end = cut.length;
                for (int i = 1; i < cut.length; i++) {
                    if (STOP.matcher(cut[i]).matches() && !FUNCS.matcher(cut[i]).matches()) {
                        end = i;
                        break;
                    }
                }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < end; i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(cut[i]);
                }
                f = sb.toString().replaceAll("[\\s.,;:(]+$", "");
                String[] sides = f.split("\\s?(?:=|≈|∝)\\s?", 2);
                if (sides.length < 2 || sides[1].isEmpty()) continue;
                String lhs = sides[0], rhs = sides[1];
                if (lhs.matches("[a-z]{3,}")) continue;                         // "age = 5": a word
                if (!rhs.matches(".*[A-Za-zΑ-Ωα-ωπ].*")) continue;             // "x = 5": only a number
                String[] toks = rhs.trim().split("\\s+");
                boolean words = false;
                for (String t : toks) if (t.length() > 6 && t.matches("[A-Za-z]+")) words = true;
                if (words) continue;
                boolean mathy = rhs.matches(".*[+\\-−*/×·^²³⁴√].*") || rhs.matches(".*([A-Za-z][0-9]|[a-z][A-Z]|[A-Z]{2}).*")
                        || toks.length >= 2;
                if (!mathy) continue;
                f = rep(POW, f.replace('*', '·'), mm -> script(mm.group(1), SUP, "^"));
                String ctx = sentence.trim();
                out.add(new String[]{pretty(f), ctx.length() > 240 ? ctx.substring(0, 240) : ctx});
            }
        }
        return out;
    }

    private static final Pattern MATHML = Pattern.compile("(?i)<(?:\\w+:)?math\\b[\\s\\S]*?</(?:\\w+:)?math>");
    private static final Pattern MATHJAX = Pattern.compile("(?i)<script[^>]*type=[\"']math/tex[^\"']*[\"'][^>]*>([\\s\\S]*?)</script>");
    private static final Pattern IMG = Pattern.compile("(?i)<img\\b[^>]*>");
    private static final Pattern ALT = Pattern.compile("(?i)\\balt=[\"']([^\"']{3,300})[\"']");
    private static final Pattern MATHCLASS = Pattern.compile("(?i)class=[\"'][^\"']*(math|latex|tex|equation|formula)");
    private static final Pattern TEXALT = Pattern.compile("\\\\(frac|displaystyle|sqrt|alpha|lambda|cdot|times)|[\\^_]\\{");
    private static final Pattern NOISE = Pattern.compile("(?i)<script[\\s\\S]*?</script>|<style[\\s\\S]*?</style>|<(?:\\w+:)?math\\b[\\s\\S]*?</(?:\\w+:)?math>");
    private static final Pattern PARA = Pattern.compile("(?i)<(p|li|figcaption|blockquote|h[2-4])\\b[^>]*>([\\s\\S]*?)</\\1>");
    private static final Pattern TEXT_TEX = Pattern.compile("\\\\\\(([\\s\\S]{2,200}?)\\\\\\)|\\\\\\[([\\s\\S]{2,300}?)\\\\\\]|\\$\\$([\\s\\S]{2,300}?)\\$\\$|(?<![\\w$])\\$([^$\\n]{2,150}?)\\$(?![\\w$])");

    static List<String[]> findMath(String html) {
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher m = MATHML.matcher(html);
        while (m.find()) add(out, seen, fromMathMl(m.group()), contextBefore(html, m.start()), true);
        m = MATHJAX.matcher(html);
        while (m.find()) add(out, seen, Html.decode(m.group(1)), contextBefore(html, m.start()), true);
        m = IMG.matcher(html);
        while (m.find()) {
            String tag = m.group();
            Matcher a = ALT.matcher(tag);
            if (!a.find()) continue;
            String alt = Html.decode(a.group(1));
            if (MATHCLASS.matcher(tag).find() || TEXALT.matcher(alt).find()) add(out, seen, alt, contextBefore(html, m.start()), true);
        }
        String body = NOISE.matcher(html).replaceAll(" ");
        StringBuilder tb = new StringBuilder();
        m = PARA.matcher(body);
        while (m.find()) {
            if (tb.length() > 0) tb.append('\n');
            tb.append(Html.text(m.group(2)).replaceAll("\\s+", " ").trim());
        }
        String text = tb.length() > 0 ? tb.toString() : Html.text(body);
        m = TEXT_TEX.matcher(text);
        while (m.find()) {
            String t = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            if (m.group(4) != null && !t.matches("(?s).*[\\\\^_=].*")) continue;     // "$5 and $10": prices
            int start = text.lastIndexOf('\n', m.start()) + 1;
            String ctx = text.substring(start, Math.min(text.length(), m.end() + 60)).replaceAll("\\s+", " ");
            add(out, seen, t, ctx.length() > 240 ? ctx.substring(0, 240) : ctx, true);
        }
        for (String[] p : plainFormulas(text)) add(out, seen, p[0], p[1], false);
        return out;
    }

    private static void add(List<String[]> out, Set<String> seen, String raw, String ctx, boolean tex) {
        if (out.size() >= MAX_MATH || raw == null) return;
        String f = tex ? pretty(raw) : raw.replaceAll("\\s+", " ").trim();
        String key = f.replaceAll("\\s+", "");
        if (!goodFormula(f) || !seen.add(key)) return;
        out.add(new String[]{f, ctx == null ? "" : ctx});
    }

    // ================================================================== pictures

    private static final Pattern BAD_PIC = Pattern.compile("(?i)logo|icon|favicon|sprite|avatar|author|byline|profile|placeholder|blank|spacer|pixel|tracking|badge|button|banner|advert|/ads?/|doubleclick|gravatar|emoji|loader|loading|default[-_]?image|no[-_]?image|1x1|share|social|whatsapp|facebook|twitter|subscribe|app[-_]?store|google[-_]?play|newsletter|promo|thumb[-_]?small");
    private static final Pattern SRCSET = Pattern.compile("(?i)\\b(?:data-)?srcset=[\"']([^\"']+)[\"']");
    private static final Pattern WIDTH = Pattern.compile("(?i)\\bwidth=[\"']?(\\d+)");
    private static final Pattern HEIGHT = Pattern.compile("(?i)\\bheight=[\"']?(\\d+)");
    private static final Pattern ARTICLE = Pattern.compile("(?i)<article\\b[\\s\\S]*?</article>");
    private static final Pattern FIGURE = Pattern.compile("(?i)<figure\\b[\\s\\S]*?</figure>");
    private static final Pattern FIGCAP = Pattern.compile("(?i)<figcaption\\b[^>]*>([\\s\\S]*?)</figcaption>");
    private static final Pattern ALT_ANY = Pattern.compile("(?i)\\balt=[\"']([^\"']*)[\"']");
    private static final Pattern ALT_LONG = Pattern.compile("(?i)\\balt=[\"']([^\"']{12,})[\"']");
    private static final Pattern META = Pattern.compile("(?i)<meta\\b[^>]*>");
    private static final Pattern META_CONTENT = Pattern.compile("(?i)content=[\"']([^\"']+)[\"']");

    private static String absUrl(String u, String base) {
        u = Html.decode(u == null ? "" : u.trim());
        if (u.isEmpty() || u.toLowerCase(Locale.ROOT).startsWith("data:")) return "";
        try {
            return new URL(new URL(base), u).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String imgSrc(String tag) {
        Matcher s = SRCSET.matcher(tag);
        if (s.find()) {
            String best = "";
            double bw = -1;
            for (String part : s.group(1).split(",")) {
                String[] uw = part.trim().split("\\s+");
                if (uw.length == 0 || uw[0].isEmpty()) continue;
                double n = 1;
                if (uw.length > 1) {
                    try {
                        n = Double.parseDouble(uw[1].replaceAll("[^0-9.]", ""));
                    } catch (NumberFormatException e) {
                        n = 1;
                    }
                }
                if (n > bw && n <= 1600) {
                    bw = n;
                    best = uw[0];
                }
            }
            if (!best.isEmpty()) return best;
        }
        for (String a : new String[]{"data-src", "data-lazy-src", "data-original", "data-hi-res-src", "src"}) {
            Matcher m = Pattern.compile("(?i)\\b" + a + "=[\"']([^\"']+)[\"']").matcher(tag);
            if (m.find() && !m.group(1).toLowerCase(Locale.ROOT).startsWith("data:")) return m.group(1);
        }
        return "";
    }

    private static boolean tooSmall(String tag) {
        Matcher w = WIDTH.matcher(tag);
        Matcher h = HEIGHT.matcher(tag);
        try {
            if (w.find() && Integer.parseInt(w.group(1)) < 200) return true;
            if (h.find() && Integer.parseInt(h.group(1)) < 120) return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
        return false;
    }

    static String picKey(String u) {
        String k = u.replaceAll("[?#].*$", "").replaceAll("(?i)[-_](\\d{2,4}x\\d{2,4}|w\\d{2,4}|\\d{3,4})(?=\\.\\w+$)", "")
                .toLowerCase(Locale.ROOT);
        return k.substring(k.lastIndexOf('/') + 1);
    }

    private static String meta(String html, String prop) {
        Matcher m = META.matcher(html);
        Pattern p = Pattern.compile("(?i)(?:property|name)=[\"']" + Pattern.quote(prop) + "[\"']");
        while (m.find()) {
            if (!p.matcher(m.group()).find()) continue;
            Matcher c = META_CONTENT.matcher(m.group());
            if (c.find()) return c.group(1);
        }
        return "";
    }

    // ================================================================== only real photos of this story

    /** Adverts, magazine covers, promotions: never shown. */
    private static final Pattern NOT_NEWS = Pattern.compile("(?i)magazine|cover\\s*(story|page|image)?\\b|front\\s*page|subscribe|subscription|e-?paper|print edition|(this|latest|current) (week'?s )?issue|advertis|sponsored|promoted|partner content|also read|read more|related|recommended|trending|download (the |our )?app|newsletter|follow us|join (our|us)|whatsapp channel|logo|poster|banner|teaser|trailer|book cover|album");
    /** Not a real photo: drawings, renders, AI-made pictures, stock "representational" images. */
    private static final Pattern NOT_PHOTO = Pattern.compile("(?i)\\bai[- ]?(generated|created|made|image|art|illustration)|generated (by|with|using) ai|created (by|with|using) (ai|artificial)|artificial intelligence[- ]generated|midjourney|dall[- \u00B7]?e|stable diffusion|firefly|imagen\\b|gemini[- ]generated|chatgpt[- ]generated|illustrat|artist'?s (impression|concept|rendering|depiction)|artistic (impression|rendering)|\\brender(ing|ed)?\\b|\\bcgi\\b|computer[- ]generated|\\bgraphic(s)?\\b|infographic|animation|cartoon|caricature|representational|representative (image|picture|photo)|for representation|image for representation|stock (image|photo)|shutterstock|istock|canva|freepik|vecteezy|depositphotos|dreamstime|123rf|adobe stock|pixabay|unsplash|pexels");
    private static final Pattern BAD_URL = Pattern.compile("(?i)cover|magazine|promo|banner|poster|advert|sponsor|subscribe|illustrat|render|ai[-_]?gen|midjourney|dall-?e|shutterstock|istock|freepik|vecteezy|dreamstime|123rf|stock[-_]?(image|photo)");
    private static final Set<String> CAP_STOP = new HashSet<>(java.util.Arrays.asList(("this that with from have were their about after there which would could when where what into over under than then them they been more most also said says will year years first last "
            + "photo photos image images picture file credit pti reuters agency press handout getty afp "
            + "while during people other some such these those very just only being before between").split("\\s+")));
    private static final Pattern WORD4 = Pattern.compile("[a-z]{4,}");

    private static Set<String> roots(String s) {
        Set<String> out = new HashSet<>();
        Matcher m = WORD4.matcher(s.toLowerCase(Locale.ROOT));
        while (m.find()) {
            String w = m.group();
            if (!CAP_STOP.contains(w)) out.add(w.length() > 5 ? w.substring(0, 5) : w);
        }
        return out;
    }

    /**
     * Keeps only real photos that belong to this story. The main picture the newspaper chose (the first) needs only
     * to pass the "not an advert / not a real photo" checks; every other picture also needs a caption that shares a
     * real word with the headline or the story.
     */
    static List<String[]> keepPics(List<String[]> pics, String title, String story) {
        Set<String> about = roots(title + " " + story);
        List<String[]> out = new ArrayList<>();
        for (int i = 0; i < pics.size(); i++) {
            String u = pics.get(i)[0], cap = pics.get(i)[1] == null ? "" : pics.get(i)[1];
            String path = u.replaceFirst("^https?://[^/]+", "");
            if (NOT_NEWS.matcher(cap).find() || NOT_PHOTO.matcher(cap).find() || BAD_URL.matcher(path).find()) continue;
            if (i > 0) {
                if (cap.trim().isEmpty()) continue;
                boolean shared = false;
                for (String w : roots(cap)) if (about.contains(w)) shared = true;
                if (!shared) continue;
            }
            out.add(new String[]{u, cap});
        }
        return out;
    }

    private static final Pattern AI_MARK = Pattern.compile("(?i)trainedAlgorithmicMedia|compositeWithTrainedAlgorithmicMedia|algorithmicMedia|c2pa\\.ai_generat|\"ai_generated\"|Generated by AI|DALL[-\u00B7]?E|Midjourney|Stable Diffusion|Adobe Firefly|OpenAI");

    /** AI-made pictures often say so inside the file (IPTC / C2PA "made by an AI" labels). */
    static boolean aiMade(byte[] data) {
        String s = new String(data, 0, Math.min(data.length, 512 * 1024), java.nio.charset.StandardCharsets.ISO_8859_1);
        return AI_MARK.matcher(s).find();
    }

    private static final Pattern SIDE = Pattern.compile("(?i)<(aside|nav|footer|header|form)\\b[\\s\\S]*?</\\1>");
    private static final Pattern SIDE_CLASS = Pattern.compile("(?i)(class|id)=[\"'][^\"']*(related|recommend|sidebar|promo|widget|trending|also-?read|more-?stories|newsletter|subscribe|magazine|advert|sponsor|\\bads?\\b|outbrain|taboola)");

    static List<String[]> findPics(String html, String base) {
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String main = meta(html, "og:image");
        if (main.isEmpty()) main = meta(html, "twitter:image");
        if (main.isEmpty()) main = meta(html, "twitter:image:src");
        String mainCap = meta(html, "og:image:alt");
        if (mainCap.isEmpty()) mainCap = meta(html, "twitter:image:alt");

        Matcher am = ARTICLE.matcher(html);
        String body = am.find() ? am.group() : html;
        body = SIDE.matcher(body).replaceAll(" ");      // side boxes (related stories, promotions) are not the story
        List<String[]> figs = new ArrayList<>();
        Matcher f = FIGURE.matcher(body);
        while (f.find()) {
            if (SIDE_CLASS.matcher(body.substring(Math.max(0, f.start() - 500), f.start())).find()) continue;
            Matcher img = IMG.matcher(f.group());
            if (!img.find() || tooSmall(img.group())) continue;
            Matcher cap = FIGCAP.matcher(f.group());
            Matcher alt = ALT_ANY.matcher(img.group());
            String c = cap.find() ? Html.text(cap.group(1)) : alt.find() ? alt.group(1) : "";
            figs.add(new String[]{imgSrc(img.group()), c});
        }
        if (figs.isEmpty()) {
            Matcher i = IMG.matcher(body);
            while (i.find() && figs.size() < MAX_PICS) {
                Matcher alt = ALT_LONG.matcher(i.group());
                if (!alt.find() || tooSmall(i.group())) continue;
                figs.add(new String[]{imgSrc(i.group()), alt.group(1)});
            }
        }
        if (!main.isEmpty()) {
            String cap = mainCap;
            String mk = picKey(absUrl(main, base));
            for (String[] fg : figs) {
                if (picKey(absUrl(fg[0], base)).equals(mk) && !fg[1].isEmpty()) {
                    cap = fg[1];
                    break;
                }
            }
            addPic(out, seen, main, cap, base);
        }
        for (String[] fg : figs) addPic(out, seen, fg[0], fg[1], base);
        return out;
    }

    private static void addPic(List<String[]> out, Set<String> seen, String u, String cap, String base) {
        String url = absUrl(u, base);
        if (url.isEmpty() || !url.matches("(?i)https?:.*") || BAD_PIC.matcher(url).find()
                || url.matches("(?i).*\\.(svg|gif)(\\?.*)?$") || out.size() >= MAX_PICS) return;
        if (!seen.add(picKey(url))) return;
        String c = Html.decode(cap == null ? "" : cap).replaceAll("\\s+", " ").trim();
        out.add(new String[]{url, c.length() > 300 ? c.substring(0, 300) : c});
    }
}
