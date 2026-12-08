package dev.stararchive.api.application.reading;

import dev.stararchive.api.domain.KnowledgeContent.Situation;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public enum ReadingTopic {
    GENERAL, ROMANCE, RECONNECTION, CAREER, MONEY, RELATIONSHIPS;

    private static final int DIRECT_HINT_WEIGHT = 2;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private static final Map<ReadingTopic, List<String>> DIRECT_HINTS = Map.of(
            ROMANCE, List.of("연애", "썸", "좋아하는사람", "데이트", "고백"),
            RECONNECTION, List.of("재회", "헤어진", "전애인", "다시연락"),
            CAREER, List.of("직장", "이직", "취업", "면접", "업무", "커리어", "채용"),
            MONEY, List.of("금전", "예산", "지출", "저축", "수입", "투자", "월급"),
            RELATIONSHIPS, List.of("인간관계", "친구", "동료", "가족", "갈등", "친분"));

    // A surrounding phrase contributes at most one point per topic. A lone colloquial phrase can
    // select a topic, but cannot outrank a direct hint. An unresolved tie remains GENERAL.
    private static final Map<ReadingTopic, Pattern> CONTEXT_HINTS = Map.of(
            ROMANCE, Pattern.compile("(?:나|저)(?:한테|에게)마음이?있|(?:나|저)만보고싶"
                    + "|좋(?:아한다고|다고)(?:말|전).{0,28}(?:사이|관계).{0,8}어색"),
            RECONNECTION, Pattern.compile("다시만나|(?:옛|전)연인|옛애인|전(?:남친|여친)"
                    + "|(?:예)?전에사귀던|끝난(?:사이|관계).{0,18}(?:그리워|다시이어)"),
            CAREER, Pattern.compile("(?:업무(?:용|에쓰는)?|부서|팀|프로젝트)예산|회사(?:를)?옮[기길긴겨겼]"
                    + "|지원서.{0,20}(?:붙을|붙었|합격|채용|결과)|(?:최종|채용|입사)인터뷰"
                    + "|인터뷰.{0,14}(?:붙을|붙었|합격)"),
            MONEY, Pattern.compile("고정비|카드값|돈.{0,6}(?:들어[오올왔]|나가|모으|갚)"
                    + "|(?<!업무)(?<!부서)(?<!팀)(?<!프로젝트)(?:예산|지출|금전|월급|수입)(?:이|가)?(?:때문에|문제로)"),
            RELATIONSHIPS, Pattern.compile("같이지내는.{0,8}(?:사람|상대).{0,8}눈치"
                    + "|모임.{0,16}(?:일정|준비|정리|역할)"));

    static ReadingTopic infer(String question) {
        String normalized = Normalizer.normalize(question, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String text = WHITESPACE.matcher(normalized).replaceAll("");
        ReadingTopic best = GENERAL;
        int highest = 0;
        for (var topic : values()) {
            int direct = (int) DIRECT_HINTS.getOrDefault(topic, List.of()).stream().filter(text::contains).count();
            var context = CONTEXT_HINTS.get(topic);
            int score = direct * DIRECT_HINT_WEIGHT + (context != null && context.matcher(text).find() ? 1 : 0);
            if (score > highest) {
                highest = score;
                best = topic;
            } else if (score > 0 && score == highest) {
                best = GENERAL;
            }
        }
        return best;
    }

    Situation situation() {
        return this == GENERAL ? null : Situation.valueOf(name());
    }
}
