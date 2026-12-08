package dev.stararchive.api.application.reading;

import dev.stararchive.api.domain.KnowledgeContent.Situation;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public enum ReadingTopic {
    GENERAL, ROMANCE, RECONNECTION, CAREER, MONEY, RELATIONSHIPS;

    private static final Map<ReadingTopic, List<String>> HINTS = Map.of(
            ROMANCE, List.of("연애", "썸", "좋아하는 사람", "데이트", "고백"),
            RECONNECTION, List.of("재회", "헤어진", "전 애인", "다시 연락", "다시 만나"),
            CAREER, List.of("직장", "이직", "취업", "면접", "업무", "커리어", "채용"),
            MONEY, List.of("금전", "예산", "지출", "저축", "수입", "투자", "월급"),
            RELATIONSHIPS, List.of("인간관계", "친구", "동료", "가족", "갈등", "친분"));

    static ReadingTopic infer(String question) {
        String text = Normalizer.normalize(question, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        ReadingTopic best = GENERAL;
        int highest = 0;
        for (var topic : values()) {
            int score = (int) HINTS.getOrDefault(topic, List.of()).stream().filter(text::contains).count();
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
