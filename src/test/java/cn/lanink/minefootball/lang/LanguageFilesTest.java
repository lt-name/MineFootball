package cn.lanink.minefootball.lang;

import cn.nukkit.lang.LangCode;
import cn.nukkit.lang.PluginI18n;
import cn.nukkit.plugin.PluginBase;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LanguageFilesTest {
    private static final LangCode[] LANGS = {LangCode.zh_CN, LangCode.en_US};
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{%\\d+}");

    @Test
    public void languageFilesShareTheSameKeysAndPlaceholders() throws IOException {
        Map<String, String> zh = readLangFile("language/zh_CN.lang");
        Map<String, String> en = readLangFile("language/en_US.lang");
        assertFalse(zh.isEmpty());
        assertEquals(zh.keySet(), en.keySet());
        for (Map.Entry<String, String> entry : zh.entrySet()) {
            String key = entry.getKey();
            String zhValue = entry.getValue();
            String enValue = en.get(key);
            assertFalse(key, zhValue.isEmpty());
            assertFalse(key, enValue.isEmpty());
            assertEquals(key, placeholders(zhValue), placeholders(enValue));
        }
    }

    @Test
    public void pluginI18nLoadsBothLanguageFiles() throws IOException {
        PluginBase plugin = new PluginBase() {
            @Override
            public File getFile() {
                return new File("MineFootball.jar");
            }
        };
        PluginI18n i18n = new PluginI18n(plugin);
        for (LangCode lang : LANGS) {
            String resource = "language/" + lang.name() + ".lang";
            Map<String, String> expected = readLangFile(resource);
            try (InputStream stream = LanguageFilesTest.class.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(resource, stream);
                i18n.addLang(lang, stream);
            }
            for (Map.Entry<String, String> entry : expected.entrySet()) {
                assertEquals(lang + ":" + entry.getKey(), entry.getValue(),
                        i18n.getOrOriginal(lang, entry.getKey()));
            }
        }
        assertTrue(i18n.getOrOriginal(LangCode.zh_CN, "minefootball.match.waiting.countdown")
                .startsWith(" "));
        assertTrue(i18n.getOrOriginal(LangCode.en_US, "minefootball.match.waiting.countdown")
                .startsWith(" "));
    }

    private static Set<String> placeholders(String value) {
        Set<String> result = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(value);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }

    private static Map<String, String> readLangFile(String resource) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        try (InputStream stream = LanguageFilesTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(resource, stream);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
                        continue;
                    }
                    String[] parts = line.split("=", 2);
                    String previous = result.put(parts[0], parts[1]);
                    assertNull("Duplicate key: " + parts[0], previous);
                }
            }
        }
        return result;
    }
}
