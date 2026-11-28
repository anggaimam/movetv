package com.wiggleplay.app.games.fishing.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A tiny JSON reader (objects, arrays, numbers, strings, booleans, null) so the world logic stays plain Java and runs in
 * JVM tests without the Android {@code org.json} classes. Objects become {@code Map<String,Object>}, arrays
 * {@code List<Object>}, numbers {@code Double}.
 */
public final class MiniJson {
    private final String s;
    private int i;

    private MiniJson(String s) {
        this.s = s;
    }

    /**
     * Parses a JSON text.
     * @param text the text
     * @return the value
     */
    public static Object parse(String text) {
        MiniJson p = new MiniJson(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i != text.length()) throw new IllegalArgumentException("trailing text at " + p.i);
        return v;
    }

    /**
     * Reads a number from a parsed object.
     * @param o the object (a Map)
     * @param key the key
     * @param def value if missing
     * @return the number
     */
    @SuppressWarnings("unchecked")
    public static double num(Object o, String key, double def) {
        Object v = ((Map<String, Object>) o).get(key);
        return v instanceof Double ? (Double) v : def;
    }

    /**
     * Reads a string from a parsed object.
     * @param o the object (a Map)
     * @param key the key
     * @param def value if missing
     * @return the string
     */
    @SuppressWarnings("unchecked")
    public static String str(Object o, String key, String def) {
        Object v = ((Map<String, Object>) o).get(key);
        return v instanceof String ? (String) v : def;
    }

    /**
     * Reads a child object or array.
     * @param o the object (a Map)
     * @param key the key
     * @return the child, or null
     */
    @SuppressWarnings("unchecked")
    public static Object get(Object o, String key) {
        return ((Map<String, Object>) o).get(key);
    }

    private void ws() {
        while (i < s.length() && s.charAt(i) <= ' ') i++;
    }

    private Object value() {
        char c = s.charAt(i);
        if (c == '{') {
            i++;
            Map<String, Object> m = new HashMap<>();
            ws();
            if (s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                String k = string();
                ws();
                expect(':');
                ws();
                m.put(k, value());
                ws();
                if (s.charAt(i) == ',') { i++; continue; }
                expect('}');
                return m;
            }
        }
        if (c == '[') {
            i++;
            List<Object> l = new ArrayList<>();
            ws();
            if (s.charAt(i) == ']') { i++; return l; }
            while (true) {
                ws();
                l.add(value());
                ws();
                if (s.charAt(i) == ',') { i++; continue; }
                expect(']');
                return l;
            }
        }
        if (c == '"') return string();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int st = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (st == i) throw new IllegalArgumentException("bad json at " + i);
        return Double.valueOf(s.substring(st, i));
    }

    private void expect(char c) {
        if (s.charAt(i) != c) throw new IllegalArgumentException("expected " + c + " at " + i);
        i++;
    }

    private String string() {
        expect('"');
        StringBuilder b = new StringBuilder();
        while (s.charAt(i) != '"') {
            char c = s.charAt(i++);
            if (c == '\\') {
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                    default: b.append(e);
                }
            } else {
                b.append(c);
            }
        }
        i++;
        return b.toString();
    }
}
