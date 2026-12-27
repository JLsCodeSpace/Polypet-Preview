package cn.edu.buaa.soft.polypet.plugin.windownotes;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Locale;
import java.util.Objects;

/** 只保存匹配所需的字段。窗口身份仅在本次启用中有效，重新加载后需用户改绑。 */
record Binding(Scope scope, String executable, String keyword, @JsonIgnore WindowSnapshot.Identity instance) {
    enum Scope {
        TITLE("应用 + 标题关键词") {
            @Override
            boolean accepts(Binding rule, WindowSnapshot window) {
                return window.title().toLowerCase(Locale.ROOT).contains(rule.keyword.toLowerCase(Locale.ROOT));
            }
        },
        APP("整个应用") {
            @Override
            boolean accepts(Binding rule, WindowSnapshot window) {
                return true;
            }
        },
        WINDOW("仅这个窗口") {
            @Override
            boolean accepts(Binding rule, WindowSnapshot window) {
                return window.identity().equals(rule.instance);
            }
        };

        private final String label;

        Scope(String label) {
            this.label = label;
        }

        abstract boolean accepts(Binding rule, WindowSnapshot window);

        @Override
        public String toString() {
            return label;
        }
    }

    Binding {
        Objects.requireNonNull(scope);
        if (executable.isBlank() || executable.length() > 32768) {
            throw new IllegalArgumentException("请先选择可识别的应用");
        }
        keyword = scope == Scope.TITLE ? Objects.requireNonNull(keyword).strip() : "";
        if (scope == Scope.TITLE && (keyword.isEmpty() || keyword.length() > 8192)) {
            throw new IllegalArgumentException("请填写标题中的稳定片段，例如文件名");
        }
        if (scope != Scope.WINDOW) {
            instance = null;
        }
    }

    boolean matches(WindowSnapshot window) {
        return window != null && executable.equalsIgnoreCase(window.executable()) && scope.accepts(this, window);
    }

    boolean expired() {
        return scope == Scope.WINDOW && instance == null;
    }

    String summary() {
        return WindowSnapshot.appName(executable) + "  ·  " + (scope == Scope.TITLE ? keyword : scope);
    }

    /** 只生成可修改的建议，不从标题推断真实路径或网址。 */
    static String suggest(String title) {
        String part = title.replaceFirst("^[●•*\\s]+", "").strip();
        String[] pieces = part.split("\\s+[-–—|]\\s+");
        for (String piece : pieces) {
            String name = WindowSnapshot.appName(piece.strip()).replaceFirst("\\s*\\*+$", "");
            if (name.matches(".+\\.[\\p{L}\\d_+-]{1,16}")) {
                return name;
            }
        }
        return pieces.length == 0 ? "" : pieces[0].strip();
    }
}
