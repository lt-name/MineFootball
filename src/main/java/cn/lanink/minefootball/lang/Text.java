package cn.lanink.minefootball.lang;

/**
 * 可延后到渲染时再按语言解析的文本，避免广播消息提前固定成单一语言。
 */
public final class Text {
    private final String key;
    private final Object[] args;

    public Text(String key, Object... args) {
        this.key = key;
        this.args = args;
    }

    public String key() {
        return this.key;
    }

    public Object[] args() {
        return this.args;
    }
}
