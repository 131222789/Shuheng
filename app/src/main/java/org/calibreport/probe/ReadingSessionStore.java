package org.calibreport.probe;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Strict, bounded, platform-neutral snapshot codec for the open-book session. */
final class ReadingSessionStore {
    static final int MAX_TABS = 256;
    static final int MAX_TITLE_CHARS = 512;
    static final int MAX_SNAPSHOT_CHARS = 1024 * 1024;
    private static final String HEADER = "SHUHENG_SESSIONS_1";
    private static final String KEY = "[a-f0-9]{64}";

    static final class Snapshot {
        final List<ReadingSessions.Tab> tabs;
        final String activeKey;
        final boolean resumeOnLaunch;
        final boolean tabBarOpen;
        Snapshot(List<ReadingSessions.Tab> tabs, String activeKey, boolean resumeOnLaunch, boolean tabBarOpen) {
            this.tabs = new ArrayList<>(tabs);
            this.activeKey = activeKey;
            this.resumeOnLaunch = resumeOnLaunch;
            this.tabBarOpen = tabBarOpen;
        }
    }

    private ReadingSessionStore() {}

    static String encode(List<ReadingSessions.Tab> tabs, String activeKey, boolean resumeOnLaunch, boolean tabBarOpen) {
        if (tabs == null || tabs.size() > MAX_TABS) throw new IllegalArgumentException("阅读标签数量超出限制");
        if (!tabs.isEmpty() && activeKey == null) throw new IllegalArgumentException("活动标签缺失");
        Set<String> seen = new HashSet<>();
        StringBuilder out = new StringBuilder(128);
        out.append(HEADER).append('\n');
        out.append(activeKey == null ? "-" : checkedKey(activeKey)).append('\n');
        out.append(resumeOnLaunch && activeKey != null ? '1' : '0').append('\n');
        out.append(tabBarOpen && !tabs.isEmpty() ? '1' : '0').append('\n');
        out.append(tabs.size()).append('\n');
        for (ReadingSessions.Tab tab : tabs) {
            if (tab == null) throw new IllegalArgumentException("阅读标签无效");
            String key = checkedKey(tab.key);
            if (!seen.add(key)) throw new IllegalArgumentException("阅读标签重复");
            String title = tab.title == null ? "未命名电子书" : tab.title;
            if (title.length() > MAX_TITLE_CHARS) throw new IllegalArgumentException("书名过长");
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(title.getBytes(StandardCharsets.UTF_8));
            out.append(key).append('\t').append(tab.legacy ? '1' : '0').append('\t').append(encoded).append('\n');
        }
        if (activeKey != null && !seen.contains(activeKey)) throw new IllegalArgumentException("活动标签不存在");
        if (out.length() > MAX_SNAPSHOT_CHARS) throw new IllegalArgumentException("阅读会话记录过大");
        return out.toString();
    }

    static Snapshot decode(String raw) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_SNAPSHOT_CHARS) throw new IllegalArgumentException("阅读会话记录缺失或过大");
        String[] lines = raw.split("\\n", -1);
        if (lines.length < 5 || !HEADER.equals(lines[0])) throw new IllegalArgumentException("阅读会话版本无效");
        String active = "-".equals(lines[1]) ? null : checkedKey(lines[1]);
        boolean resume = flag(lines[2]);
        boolean bar = flag(lines[3]);
        int count;
        try { count = Integer.parseInt(lines[4]); } catch (NumberFormatException e) { throw new IllegalArgumentException("阅读标签数量无效"); }
        if (count < 0 || count > MAX_TABS || lines.length != count + 6 && lines.length != count + 5) throw new IllegalArgumentException("阅读标签数量与记录不一致");
        if (lines.length == count + 6 && !lines[lines.length - 1].isEmpty()) throw new IllegalArgumentException("阅读会话存在多余数据");
        if (count > 0 && active == null) throw new IllegalArgumentException("活动标签缺失");
        List<ReadingSessions.Tab> tabs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < count; i++) {
            String[] fields = lines[5 + i].split("\\t", -1);
            if (fields.length != 3) throw new IllegalArgumentException("阅读标签记录无效");
            String key = checkedKey(fields[0]);
            if (!seen.add(key)) throw new IllegalArgumentException("阅读标签重复");
            boolean legacy = flag(fields[1]);
            String title = decodeTitle(fields[2]);
            if (title.length() > MAX_TITLE_CHARS) throw new IllegalArgumentException("书名过长");
            tabs.add(new ReadingSessions.Tab(key, title.isEmpty() ? "未命名电子书" : title, legacy));
        }
        if (active != null && !seen.contains(active)) throw new IllegalArgumentException("活动标签不存在");
        if (tabs.isEmpty()) { active = null; resume = false; bar = false; }
        return new Snapshot(tabs, active, resume, bar);
    }

    private static boolean flag(String value) {
        if ("1".equals(value)) return true;
        if ("0".equals(value)) return false;
        throw new IllegalArgumentException("阅读会话标记无效");
    }
    private static String checkedKey(String value) {
        if (value == null || !value.matches(KEY)) throw new IllegalArgumentException("书籍标识无效");
        return value;
    }
    private static String decodeTitle(String value) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(value);
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (IllegalArgumentException | CharacterCodingException e) {
            throw new IllegalArgumentException("书名编码无效");
        }
    }
}
