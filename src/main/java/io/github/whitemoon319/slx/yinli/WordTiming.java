/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.PluginLyricLine;
import com.hchen.superlyricx.plugin.api.PluginLyricWord;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tokenization and weights adapted from WhiteMoon319/Yinli FakeQrc (ccb4a26).
 * Use the time boundaries already parsed by QQ or the SuperLyricX parser. */
final class WordTiming {
    private WordTiming() {}
    private static final double LATIN_SYLLABLE_WEIGHT = 1.45;
    private static final double FINAL_VOCAL_BOOST = 1.25;
    private static final String SHORT_PARTICLES = "的了着吗呢吧啊呀哦嗯嘛啦呗么";

    static List<PluginLyricLine> estimate(List<PluginLyricLine> lines, long duration) {
        // Do not mix synthetic and actual timings, even when individual rows lack words.
        int chars = 0;
        for (PluginLyricLine line : lines) {
            if (!line.getWords().isEmpty() || line.getText().length() > 2048) return lines;
            chars += line.getText().length();
            if (chars > 48000) return lines;
        }
        List<PluginLyricLine> result = new ArrayList<>(lines.size());
        int remaining = 3600;
        for (PluginLyricLine line : lines) {
            long start = line.getStartMs(), end = line.getEndMs();
            // SuperLyricX marks an open final LRC row with Integer.MAX_VALUE.
            boolean open = end == Integer.MAX_VALUE && line == lines.get(lines.size() - 1);
            if (open && duration > start && duration - start <= 8000L) {
                end = duration;
                open = false;
            }
            List<String> tokens = tokenize(line.getText());
            if (tokens.isEmpty() || start < 0 || start > 86400000L || (!open && end > 86400000L)
                    || tokens.size() > 512 || tokens.size() > remaining) {
                result.add(line);
                continue;
            }
            double[] weights = new double[tokens.size()];
            int lastVocal = -1;
            for (int i = 0; i < weights.length; i++) {
                weights[i] = weight(tokens.get(i));
                if (hasVowelOrDigit(tokens.get(i))) lastVocal = i;
            }
            if (lastVocal < 0) {
                result.add(line);
                continue;
            }
            weights[lastVocal] *= FINAL_VOCAL_BOOST;
            double total = 0, sum = 0;
            for (double value : weights) total += value;
            if (open) end = start + Math.min(8000L, Math.max(500L, Math.round(total * 330.0)));
            long span = end - start;
            if (span < tokens.size()) {
                result.add(line);
                continue;
            }
            long cursor = start;
            List<PluginLyricWord> words = new ArrayList<>(tokens.size());
            for (int i = 0; i < weights.length; i++) {
                sum += weights[i];
                int left = weights.length - i - 1;
                long boundary = left == 0 ? end : Math.max(cursor + 1,
                        Math.min(start + Math.round(span * sum / total), end - left));
                words.add(new PluginLyricWord(tokens.get(i), cursor, boundary));
                cursor = boundary;
            }
            remaining -= words.size();
            result.add(new PluginLyricLine(start, end, line.getText(), line.getTranslation(), line.getPhonetic(), words));
        }
        return result;
    }

    /**
     * 按码点分词：拉丁文字（含重音字母）和数字聚成一个词，汉字/假名等逐字成词。
     * 组合附加符号、表情的 ZWJ 序列及国旗区域指示符附着到同一个词，避免零宽字符单独计时。
     * 拼接结果与原文完全一致（SuperLyric 要求 words 串联 == 行文本）。
     */
    static List<String> tokenize(String text) {
        ArrayList<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        StringBuilder latin = new StringBuilder();
        boolean joinNext = false;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int width = Character.charCount(cp);
            String piece = new String(Character.toChars(cp));
            i += width;
            if (joinNext) {
                appendLast(out, piece);
                joinNext = false;
                continue;
            }
            if (latin.length() > 0 && isWordPart(cp)) {
                latin.appendCodePoint(cp);
                continue;
            }
            if (isWordStart(cp)) {
                if (latin.length() > 0) {
                    out.add(latin.toString());
                    latin.setLength(0);
                }
                latin.appendCodePoint(cp);
                continue;
            }
            if (latin.length() > 0) {
                out.add(latin.toString());
                latin.setLength(0);
            }
            if (cp == 0x200D && !out.isEmpty()) { // zero width joiner
                appendLast(out, piece);
                joinNext = true;
                continue;
            }
            if (!out.isEmpty() && (isCombining(cp) || isVariationSelector(cp) || isEmojiModifier(cp))) {
                appendLast(out, piece);
                continue;
            }
            if (!out.isEmpty() && isRegionalIndicator(cp)) {
                String last = out.get(out.size() - 1);
                if (last.codePointCount(0, last.length()) == 1
                        && isRegionalIndicator(last.codePointAt(0))) {
                    appendLast(out, piece);
                    continue;
                }
            }
            out.add(piece);
        }
        if (latin.length() > 0) out.add(latin.toString());
        return out;
    }

    private static void appendLast(List<String> out, String piece) {
        if (out.isEmpty()) out.add(piece);
        else out.set(out.size() - 1, out.get(out.size() - 1) + piece);
    }

    private static boolean isWordStart(int cp) {
        return Character.isDigit(cp)
                || (Character.isLetter(cp)
                && Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN);
    }

    private static boolean isWordPart(int cp) {
        return isWordStart(cp) || cp == '\'' || cp == '\u2019' || isCombining(cp);
    }

    private static boolean isCombining(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private static boolean isVariationSelector(int cp) {
        return cp == 0xFE0E || cp == 0xFE0F || (cp >= 0xE0100 && cp <= 0xE01EF);
    }

    private static boolean isEmojiModifier(int cp) {
        return cp >= 0x1F3FB && cp <= 0x1F3FF;
    }

    private static boolean isRegionalIndicator(int cp) {
        return cp >= 0x1F1E6 && cp <= 0x1F1FF;
    }

    private static boolean hasVowelOrDigit(String tok) {
        for (int i = 0; i < tok.length(); ) {
            int cp = tok.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) return true;
        }
        return false;
    }

    private static boolean isSmallKana(int cp) {
        return cp >= 0x3041 && cp <= 0x3096 || cp >= 0x30A1 && cp <= 0x30FA
                ? "ぁぃぅぇぉっゃゅょゎァィゥェォッャュョヮ".indexOf((char) cp) >= 0
                : false;
    }

    /** 估算拉丁文字的词权重：按音节而不是字符数，数字串按读法给较短权重。 */
    static double weight(String tok) {
        if (tok == null || tok.isEmpty()) return 0.01;
        int cp0 = tok.codePointAt(0);
        if (isWordStart(cp0)) return latinWeight(tok);
        if (Character.isWhitespace(cp0)) return 0.03;
        if (Character.isLetterOrDigit(cp0)) {
            double value = 1.0; // 汉字/假名等
            if (tok.codePointCount(0, tok.length()) == 1) {
                if (cp0 < 0x10000 && SHORT_PARTICLES.indexOf((char) cp0) >= 0) value *= 0.72;
                else if (isSmallKana(cp0)) value *= 0.55;
                else if (cp0 == 0x30FC || cp0 == 0x3093) value *= 0.85; // ー / ん
            }
            return value;
        }
        return symbolWeight(cp0);
    }

    private static double latinWeight(String tok) {
        int digits = 0;
        boolean letters = false;
        for (int i = 0; i < tok.length(); ) {
            int cp = tok.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isDigit(cp)) digits++;
            else if (Character.isLetter(cp)) letters = true;
        }
        if (!letters) return Math.max(1.0, digits * 0.85);
        double value = Math.max(1.0, syllables(tok) * LATIN_SYLLABLE_WEIGHT);
        if (digits > 0) value += digits * 0.55;
        return value;
    }

    /** 轻量英语/拉丁音节估算：元音组、词尾不发音 e、y 作元音。 */
    private static int syllables(String tok) {
        String s = Normalizer.normalize(tok.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        int groups = 0;
        int letters = 0;
        boolean prevVowel = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0300 && c <= 0x036F) continue; // combining accents from NFD
            if (!Character.isLetter(c)) {
                prevVowel = false;
                continue;
            }
            letters++;
            boolean vowel = isBasicVowel(c) || c == 'y' && isYAsVowel(s, i);
            if (vowel && !prevVowel) groups++;
            prevVowel = vowel;
        }
        if (groups > 1 && s.endsWith("e") && !s.endsWith("le")) groups--;
        return Math.max(1, Math.min(groups, Math.max(1, letters)));
    }

    private static boolean isBasicVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    private static boolean isYAsVowel(String s, int index) {
        if (index == 0) return false;
        char prev = s.charAt(index - 1);
        if (isBasicVowel(prev)) return false;
        if (index + 1 < s.length() && isBasicVowel(s.charAt(index + 1))) return false;
        return true;
    }

    /** 标点只需短暂的视觉过渡；逗号/句末标点留稍长一点，空白几乎不占时长。 */
    private static double symbolWeight(int cp) {
        switch (cp) {
            case ',':
            case '\uFF0C': // ，
            case '\u3001': // 、
            case ';':
            case '\uFF1B': // ；
            case ':':
            case '\uFF1A': // ：
                return 0.12;
            case '.':
            case '\u3002': // 。
            case '!':
            case '\uFF01': // ！
            case '?':
            case '\uFF1F': // ？
            case '\u2026': // …
                return 0.18;
            default:
                break;
        }
        int type = Character.getType(cp);
        if (type == Character.OTHER_SYMBOL || type == Character.MODIFIER_SYMBOL) return 0.15;
        if (type == Character.START_PUNCTUATION || type == Character.END_PUNCTUATION
                || type == Character.DASH_PUNCTUATION || type == Character.OTHER_PUNCTUATION
                || type == Character.CONNECTOR_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION) return 0.05;
        return 0.08;
    }
}
