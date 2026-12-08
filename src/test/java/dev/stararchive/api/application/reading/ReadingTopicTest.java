package dev.stararchive.api.application.reading;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReadingTopicTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ROMANCE | 저에게 마음이 있는지 아직 모르겠어요.
            ROMANCE | 좋아한다고 전하면 관계가 어색해질까 걱정이에요.
            ROMANCE | 고백을 받아서 다음 주에 다시 만나기로 했어요.
            RECONNECTION | 옛 연인이 다시 곁에 있고 싶다고 했어요.
            RECONNECTION | 전에 사귀던 사람이 요즘 다시 생각나.
            RECONNECTION | 전 여친이 아직 내 소식을 묻는대.
            CAREER | 회사를 옮기는 게 맞을지 모르겠어요.
            CAREER | 지원서를 벌써 제출했는데 합격 연락이 올까요?
            CAREER | 채용 인터뷰에서 어떤 경험부터 얘기할까요?
            CAREER | 업무용 예산을 산정한 근거를 설명해야 해요.
            MONEY | 고정 비를 줄일 방법을 찾고 있어요.
            MONEY | 카드　값이 늘어난 이유를 모르겠어요.
            MONEY | 돈이 다음 주에 들어오는 건지 궁금해요.
            MONEY | 월급 때문에 가족에게 할 말을 미루고 있어요.
            RELATIONSHIPS | 같이 지내는 사람 눈치가 보여요.
            RELATIONSHIPS | 모임에서 마무리 정리를 매번 제가 맡아요.
            RELATIONSHIPS | 친구가 나만 보고 싶어 하는 것 같아 걱정돼.
            GENERAL | 인터뷰 영상을 보고 질문하는 법이 궁금해졌어요.
            GENERAL | 카드 그림을 뒤집어 봤는데 무슨 뜻인지 궁금해요.
            GENERAL | 영화가 좋다고 말했어요. 어떤 장면 때문이었을까요?
            GENERAL | 그 사람이 저를 어떻게 생각하는지 궁금해요.
            GENERAL | 연애와 재회 중에 아직 질문을 정하지 않았어요.
            GENERAL | 이직과 저축 둘 다 생각이 많은데 어느 쪽부터 볼까요?
            GENERAL | 가족과 갈등이 있고 직장에서 업무가 밀려요.
            """)
    void classifiesVariantsWithoutDiscardingMixedOrUnfocusedQuestions(ReadingTopic expected, String question) {
        assertThat(ReadingTopic.infer(question)).isEqualTo(expected);
    }
}
