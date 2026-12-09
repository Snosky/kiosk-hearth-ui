// SPDX-License-Identifier: Apache-2.0
package fr.snosky.hearthui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal, pure-Java JSON parser (RFC 8259 subset) safe for both Android API 24+ and JVM tests
 * (avoids {@code org.json} stubs during host-side unit tests).
 */
final class MiniJson {
    private final String src;
    private final int len;
    private int pos;

    private MiniJson(String src) {
        this.src = src;
        this.len = src.length();
    }

    static Object parse(String json) {
        if (json == null) return null;
        String trimmed = json.trim();
        if (trimmed.isEmpty()) return null;
        try {
            MiniJson p = new MiniJson(trimmed);
            Object val = p.readValue();
            p.skipWs();
            return val;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseObject(String json) {
        Object v = parse(json);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    @SuppressWarnings("unchecked")
    static List<Object> parseArray(String json) {
        Object v = parse(json);
        return v instanceof List ? (List<Object>) v : null;
    }

    private void skipWs() {
        while (pos < len) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
            else break;
        }
    }

    private Object readValue() {
        skipWs();
        if (pos >= len) throw new IllegalStateException("Unexpected end");
        char c = src.charAt(pos);
        if (c == '{') return readObject();
        if (c == '[') return readArray();
        if (c == '"') return readString();
        if (c == 't') return readLiteral("true", Boolean.TRUE);
        if (c == 'f') return readLiteral("false", Boolean.FALSE);
        if (c == 'n') return readLiteral("null", null);
        if (c == '-' || (c >= '0' && c <= '9')) return readNumber();
        throw new IllegalStateException("Unexpected char: " + c);
    }

    private Map<String, Object> readObject() {
        pos++; // '{'
        Map<String, Object> out = new LinkedHashMap<>();
        skipWs();
        if (pos < len && src.charAt(pos) == '}') {
            pos++;
            return out;
        }
        while (pos < len) {
            skipWs();
            String key = readString();
            skipWs();
            if (pos >= len || src.charAt(pos) != ':') throw new IllegalStateException("Expected ':'");
            pos++;
            Object val = readValue();
            out.put(key, val);
            skipWs();
            if (pos < len && src.charAt(pos) == ',') {
                pos++;
                continue;
            }
            if (pos < len && src.charAt(pos) == '}') {
                pos++;
                return out;
            }
            throw new IllegalStateException("Expected ',' or '}'");
        }
        throw new IllegalStateException("Unterminated object");
    }

    private List<Object> readArray() {
        pos++; // '['
        List<Object> out = new ArrayList<>();
        skipWs();
        if (pos < len && src.charAt(pos) == ']') {
            pos++;
            return out;
        }
        while (pos < len) {
            out.add(readValue());
            skipWs();
            if (pos < len && src.charAt(pos) == ',') {
                pos++;
                continue;
            }
            if (pos < len && src.charAt(pos) == ']') {
                pos++;
                return out;
            }
            throw new IllegalStateException("Expected ',' or ']'");
        }
        throw new IllegalStateException("Unterminated array");
    }

    private String readString() {
        if (pos >= len || src.charAt(pos) != '"') throw new IllegalStateException("Expected '\"'");
        pos++;
        StringBuilder sb = new StringBuilder();
        while (pos < len) {
            char c = src.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (pos >= len) throw new IllegalStateException("Unterminated escape");
                char e = src.charAt(pos++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > len) throw new IllegalStateException("Bad unicode escape");
                        sb.append((char) Integer.parseInt(src.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default:
                        sb.append(e);
                }
            } else {
                sb.append(c);
            }
        }
        throw new IllegalStateException("Unterminated string");
    }

    private Object readLiteral(String lit, Object value) {
        if (src.startsWith(lit, pos)) {
            pos += lit.length();
            return value;
        }
        throw new IllegalStateException("Expected " + lit);
    }

    private Number readNumber() {
        int start = pos;
        if (pos < len && src.charAt(pos) == '-') pos++;
        while (pos < len && Character.isDigit(src.charAt(pos))) pos++;
        boolean isFloat = false;
        if (pos < len && src.charAt(pos) == '.') {
            isFloat = true;
            pos++;
            while (pos < len && Character.isDigit(src.charAt(pos))) pos++;
        }
        if (pos < len && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
            isFloat = true;
            pos++;
            if (pos < len && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) pos++;
            while (pos < len && Character.isDigit(src.charAt(pos))) pos++;
        }
        String raw = src.substring(start, pos);
        if (isFloat) return Double.parseDouble(raw);
        long v = Long.parseLong(raw);
        if (v >= Integer.MIN_VALUE && v <= Integer.MAX_VALUE) return (int) v;
        return v;
    }
}
