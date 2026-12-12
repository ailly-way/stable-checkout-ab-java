package example.checkout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Json {
    private Json() {}

    static Object parse(String input) {
        Parser parser = new Parser(input);
        Object value = parser.value();
        parser.space();
        if (!parser.end()) throw new IllegalArgumentException("Trailing JSON content");
        return value;
    }

    static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('\"').toString();
    }

    private static final class Parser {
        private final String text;
        private int at;

        Parser(String text) { this.text = text; }
        boolean end() { return at == text.length(); }
        void space() { while (!end() && Character.isWhitespace(text.charAt(at))) at++; }

        Object value() {
            space();
            if (end()) throw new IllegalArgumentException("Empty JSON");
            return switch (text.charAt(at)) {
                case '{' -> object();
                case '[' -> array();
                case '\"' -> string();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> number();
            };
        }

        Map<String, Object> object() {
            Map<String, Object> result = new LinkedHashMap<>();
            expect('{');
            space();
            if (take('}')) return result;
            do {
                space();
                String key = string();
                space();
                expect(':');
                result.put(key, value());
                space();
            } while (take(','));
            expect('}');
            return result;
        }

        List<Object> array() {
            List<Object> result = new ArrayList<>();
            expect('[');
            space();
            if (take(']')) return result;
            do {
                result.add(value());
                space();
            } while (take(','));
            expect(']');
            return result;
        }

        String string() {
            expect('\"');
            StringBuilder result = new StringBuilder();
            while (!end()) {
                char c = text.charAt(at++);
                if (c == '\"') return result.toString();
                if (c != '\\') { result.append(c); continue; }
                if (end()) throw new IllegalArgumentException("Incomplete escape");
                char escaped = text.charAt(at++);
                switch (escaped) {
                    case '\"', '\\', '/' -> result.append(escaped);
                    case 'b' -> result.append('\b');
                    case 'f' -> result.append('\f');
                    case 'n' -> result.append('\n');
                    case 'r' -> result.append('\r');
                    case 't' -> result.append('\t');
                    case 'u' -> {
                        if (at + 4 > text.length()) throw new IllegalArgumentException("Incomplete unicode escape");
                        result.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                        at += 4;
                    }
                    default -> throw new IllegalArgumentException("Invalid escape");
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        Object number() {
            int start = at;
            while (!end() && "-+0123456789.eE".indexOf(text.charAt(at)) >= 0) at++;
            if (start == at) throw new IllegalArgumentException("Invalid JSON value");
            String token = text.substring(start, at);
            return token.contains(".") || token.contains("e") || token.contains("E")
                    ? Double.parseDouble(token) : Long.parseLong(token);
        }

        Object literal(String token, Object value) {
            if (!text.startsWith(token, at)) throw new IllegalArgumentException("Invalid JSON literal");
            at += token.length();
            return value;
        }

        boolean take(char expected) {
            if (!end() && text.charAt(at) == expected) { at++; return true; }
            return false;
        }

        void expect(char expected) {
            if (!take(expected)) throw new IllegalArgumentException("Expected " + expected + " at " + at);
        }
    }
}

