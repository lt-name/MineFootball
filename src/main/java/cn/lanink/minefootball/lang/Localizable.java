package cn.lanink.minefootball.lang;

import cn.nukkit.lang.LangCode;

/**
 * 展示名随语言变化的枚举实现，用作翻译参数时自动按目标语言解析。
 */
public interface Localizable {
    String displayName(LangCode lang);
}
