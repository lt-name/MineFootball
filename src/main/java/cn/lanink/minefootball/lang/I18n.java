package cn.lanink.minefootball.lang;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.command.CommandSender;
import cn.nukkit.lang.LangCode;
import cn.nukkit.lang.PluginI18n;
import cn.nukkit.lang.PluginI18nManager;
import cn.nukkit.plugin.PluginBase;
import cn.nukkit.utils.LoginChainData;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于 Nukkit-MOT 内置 PluginI18n 的多语言入口。
 */
public final class I18n {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{%(\\d+)}");

    private static PluginI18n pluginI18n;
    private static LangCode serverLang = LangCode.en_US;

    private I18n() {
    }

    public static void register(PluginBase plugin) {
        pluginI18n = PluginI18nManager.register(plugin);
        serverLang = isChinese(Server.getInstance().getLanguage().getLang())
                ? LangCode.zh_CN : LangCode.en_US;
    }

    public static LangCode lang(CommandSender sender) {
        if (sender instanceof Player player) {
            return lang(player);
        }
        return serverLang;
    }

    public static LangCode lang(Player player) {
        LoginChainData data = player.getLoginChainData();
        String code = data == null ? null : data.getLanguageCode();
        if (code == null || code.isEmpty()) {
            return serverLang;
        }
        return isChinese(code) ? LangCode.zh_CN : LangCode.en_US;
    }

    public static String tr(CommandSender sender, String key, Object... args) {
        return tr(lang(sender), key, args);
    }

    public static String tr(CommandSender sender, Text text) {
        return tr(lang(sender), text);
    }

    public static String tr(Player player, String key, Object... args) {
        return tr(lang(player), key, args);
    }

    public static String tr(Player player, Text text) {
        return tr(lang(player), text);
    }

    public static String tr(LangCode lang, Text text) {
        return tr(lang, text.key(), text.args());
    }

    public static String tr(LangCode lang, String key, Object... args) {
        if (pluginI18n == null) {
            throw new IllegalStateException("I18n is not registered");
        }
        String template = pluginI18n.getOrOriginal(lang, key);
        if (template == null) {
            template = key;
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder result = new StringBuilder(template.length());
        while (matcher.find()) {
            String replacement = matcher.group();
            int index = Integer.parseInt(matcher.group(1));
            if (index >= 0 && index < args.length) {
                replacement = renderArg(lang, args[index]);
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    public static String server(String key, Object... args) {
        return tr(serverLang, key, args);
    }

    private static String renderArg(LangCode lang, Object arg) {
        if (arg == null) {
            return "";
        }
        if (arg instanceof Text nested) {
            return tr(lang, nested);
        }
        if (arg instanceof Localizable localizable) {
            return localizable.displayName(lang);
        }
        return String.valueOf(arg);
    }

    private static boolean isChinese(String code) {
        return code != null && (code.regionMatches(true, 0, "zh", 0, 2)
                || code.equalsIgnoreCase("chs") || code.equalsIgnoreCase("cht"));
    }
}
