package dev.stararchive.api.application.reading;

import dev.stararchive.api.application.draw.TarotDrawService.Selection;
import dev.stararchive.api.domain.FortuneType.Role;
import dev.stararchive.api.domain.LunarPhase.Phase;
import dev.stararchive.api.domain.TarotOrientation;
import dev.stararchive.api.domain.ZodiacMotion.Sign;

final class FortuneReadingText {
    private FortuneReadingText() {}

    static String cardThemeLabel(Selection card, ReadingTopic topic, String tag) {
        if (card.cardId().equals("SWQU") && card.orientation() == TarotOrientation.UPRIGHT && tag.equals("슬픔")) {
            return "떨어져 지내며 생긴 아쉬움";
        }
        if (card.cardId().equals("PEKI") && card.orientation() == TarotOrientation.REVERSED && tag.equals("자원남용")) {
            return "자원과 권한이 한쪽에 몰린 지점";
        }
        if (card.cardId().equals("MA14") && card.orientation() == TarotOrientation.REVERSED && tag.equals("조율")) {
            return "함께 섞기 어려운 요구";
        }
        if (card.cardId().equals("CU05") && card.orientation() == TarotOrientation.REVERSED
                && topic == ReadingTopic.CAREER && tag.equals("관계재검토")) {
            return "다시 논의되는 업무 제안";
        }
        return themeLabel(tag);
    }

    static String themeLabel(String tag) {
        return switch (tag) {
            case "불공정" -> "당사자 모두가 의견을 말할 기회";
            case "전제붕괴" -> "큰 변화 속에서도 확인할 수 있었던 사실";
            case "공개" -> "이야기를 전할 사람과 설명 범위";
            case "과잉관찰" -> "직접 확인한 사실과 전해 들은 말의 구분";
            case "기대조정" -> "지금 확인할 수 있는 작은 성과";
            case "비용" -> "범위를 넓힐 때 드는 시간과 자원";
            case "절도" -> "절제";
            case "조율" -> "서로 다른 요구의 균형";
            case "조건검증" -> "표현과 확인된 조건의 차이";
            case "과장" -> "말과 실제로 확인한 내용의 차이";
            case "재평가" -> "지금도 중요하게 느끼는 점";
            case "떠남" -> "중요하게 느껴지는 것이 달라진 지점";
            case "엄격함" -> "원칙을 지키며 예외를 살피는 기준";
            case "관용" -> "원칙과 예외의 균형";
            case "장애" -> "진행이 막힌 지점";
            case "손실" -> "선택에 따르는 비용";
            case "수치감" -> "스스로를 몰아붙이는 마음";
            case "의심" -> "확인된 사실과 추측의 구분";
            case "감정강도" -> "감정의 강도";
            case "공감경계" -> "공감하면서 지킬 경계";
            case "공동성취" -> "함께 이룬 성과";
            case "공동자원" -> "함께 쓰는 자원";
            case "공동책임" -> "함께 맡은 책임";
            case "과신점검" -> "자신 있게 짐작한 부분";
            case "과잉기대" -> "기대가 커진 부분";
            case "관계재검토" -> "관계에서 다시 살펴볼 점";
            case "관점전환" -> "다른 관점에서 볼 여지";
            case "구조점검" -> "문제를 만들거나 막는 조건";
            case "권한남용" -> "권한이 지나치게 쓰인 장면";
            case "권한점검" -> "권한이 쓰이는 방식";
            case "기대차" -> "서로 다른 기대";
            case "남은자원" -> "지금 활용할 수 있는 자원";
            case "다음단계" -> "다음 단계";
            case "목표재정렬" -> "목표의 우선순위";
            case "물적기반" -> "자원을 쓸 수 있는 조건";
            case "반복점검" -> "반복해서 확인할 기준";
            case "부담배분" -> "부담을 나누는 방식";
            case "사실확인" -> "직접 확인한 사실";
            case "새로운관심" -> "새로 생긴 관심";
            case "생활돌봄" -> "일상에서 챙길 일";
            case "소문검증" -> "전해 들은 말의 출처";
            case "소식검증" -> "들은 소식에서 확인할 점";
            case "속도조절" -> "감당할 수 있는 속도";
            case "승부의비용" -> "이기려 할 때 드는 비용";
            case "시야확인" -> "미처 보지 못한 조건";
            case "위험노출" -> "주의할 조건";
            case "인정불안" -> "인정받고 싶은 마음과 걱정";
            case "일시완화" -> "잠시 나아진 점";
            case "자원관리" -> "자원을 쓰고 남기는 방식";
            case "자원남용" -> "필요 이상으로 쓰고 있는 자원";
            case "자원불안" -> "쓸 수 있는 자원에 대한 걱정";
            case "작은성취" -> "작게 이룬 성과";
            case "잠정균형" -> "당분간 유지할 균형";
            case "장기기반" -> "오래 지킬 수 있는 기반";
            case "전환비용" -> "방식을 바꿀 때 드는 비용";
            case "전환저항" -> "방식을 바꾸기 어려운 이유";
            case "정보검증" -> "정보를 확인할 기준";
            case "정서균형" -> "감정과 현실 사이의 균형";
            case "정서변동" -> "달라지는 감정";
            case "정서정리" -> "감정을 정리할 여유";
            case "정서표현" -> "감정을 전하는 방식";
            case "조건확인" -> "확인된 조건과 남은 합의";
            case "준비부족" -> "아직 준비가 필요한 부분";
            case "학습점검" -> "배우는 과정에서 확인할 점";
            case "함께즐김" -> "함께 나누는 즐거움";
            case "해석차" -> "같은 일을 다르게 본 부분";
            default -> tag;
        };
    }

    static RoleText role(Role role) {
        return switch (role) {
            case TODAY -> new RoleText("오늘의 카드", "오늘 무엇에 먼저 주의를 줄지 가늠하는 자리예요.",
                    "일정을 시작하기 전에 한 가지 우선순위를 정해 보세요. 중간에 계획이 바뀌면 어떤 이유로 바꾸는지 한 줄 적어 보세요.",
                    "오늘 이 단서가 드러날 만한 순간은 언제인가요?", "그 순간까지 확인할 기준을 한 줄 적어 보세요.");
            case YEAR_THEME -> new RoleText("올해의 주제", "2027년 여러 선택에 두루 써 볼 기준을 찾는 자리예요.",
                    "연간 목표를 고를 때 시간과 관심을 어디에 남기고 싶은지 비교해 보세요. 비슷한 선택이 쌓이면 분기마다 기준을 다시 점검해 보세요.",
                    "2027년에 여러 번 마주쳐도 지키고 싶은 기준은 무엇인가요?", "새해 목표 중 하나를 골라 그 기준을 문장으로 적어 보세요.");
            case OPPORTUNITY -> new RoleText("열어볼 기회", "이미 보이는 선택지 중 작게 탐색할 여지가 있는 곳을 살피는 자리예요.",
                    "새 제안이나 관심사가 생기면 한 번의 대화나 짧은 체험으로 확인할 수 있는지 살펴보세요. 돌아와서 기대와 실제 경험의 차이를 적어 보세요.",
                    "관심은 있지만 아직 확인해 보지 않은 선택지가 있나요?", "부담 없이 물어볼 사람이나 확인할 정보 한 가지를 정해 보세요.");
            case ACTION_DIRECTION -> new RoleText("실천 방향", "2027년에 반복해서 실행할 수 있는 행동으로 카드를 풀어보는 자리예요.",
                    "목표가 여러 가지라면 시간을 15분만 비워 한 가지를 시험해 보세요. 다시 하기 쉬웠는지 기록하면 실천의 크기를 조절할 수 있어요.",
                    "이 주제에 15분을 쓴다면 어떤 일을 할 수 있나요?", "다시 점검할 날짜와 첫 행동을 함께 달력에 표시해 보세요.");
            case PAST -> new RoleText("과거", "이미 지나간 선택과 그때 가지고 있던 정보가 남긴 영향을 살피는 자리예요.",
                    "이전 결정을 하나 떠올리고 당시 알고 있던 사실과 뒤늦게 알게 된 사실을 나눠 적어 보세요. 같은 상황에 놓인 친한 사람에게 어떻게 말해 줄지도 생각해 보세요.",
                    "그때의 선택에서 지금까지 가져온 것은 무엇인가요?", "기억에 남는 장면 하나에 당시 상황과 내가 한 선택을 두 줄로 적어 보세요.");
            case PRESENT -> new RoleText("현재", "지금의 삶에서 직접 경험하고 있는 상황과 요구를 살피는 자리예요.",
                    "요즘 자주 신경 쓰이는 일을 하나 고르세요. 이미 확인한 사실, 내 해석, 지금 내게 필요한 것을 따로 적어 보면 대화의 출발점이 생겨요.",
                    "요즘 이 주제를 가장 선명하게 느끼는 장면은 어디인가요?", "그 장면에서 확인된 사실 한 가지와 내 요구 한 가지를 적어 보세요.");
            case RECURRING_PATTERN -> new RoleText("반복되는 패턴", "여러 장면에서 되풀이되는 선택 조건과 반응을 비교하는 자리예요.",
                    "비슷한 반응을 보였던 두 장면을 골라 직전에 있었던 일을 비교해 보세요. 다음에 그 신호를 알아차리면 평소와 다른 작은 반응을 시험해 볼 수 있어요.",
                    "비슷한 일이 반복되기 바로 전에는 어떤 신호가 있었나요?", "두 장면의 공통 신호 하나를 표시하고 다음에 할 행동을 적어 보세요.");
            case PERSONAL_STRENGTH -> new RoleText("내가 가진 힘", "지금까지 실제로 도움이 됐던 기술이나 관계 자원을 알아보는 자리예요.",
                    "어려운 일을 넘겼던 장면에서 내 행동과 받은 도움을 구체적으로 떠올려 보세요. 다시 꺼내 쓸 수 있는 자원이 있다면 접근 방법을 적어 두세요.",
                    "이미 써 본 방식 중 이번에도 사용할 수 있는 것은 무엇인가요?", "도움이 되었던 행동 하나와 필요할 때 연락할 곳을 적어 보세요.");
            case FUTURE_DIRECTION -> new RoleText("앞으로의 방향", "이후에 살펴볼 선택지와 내가 정할 수 있는 조건을 그려 보는 자리예요.",
                    "비슷하게 끌리는 두 방향이 있다면 비용이 적고 되돌리기 쉬운 단계부터 비교해 보세요. 먼저 무엇을 확인하면 선택이 쉬워질지 적어 보세요.",
                    "결정을 내리기 전에 어떤 사실을 더 확인하고 싶나요?", "바꿀 수 있는 작은 실험 하나와 멈출 기준을 정해 보세요.");
        };
    }

    static RoleText moneyOpportunity() {
        return new RoleText("열어볼 기회",
                "관심 있는 제안에 어떤 비용과 조건이 붙는지 살피는 자리예요.",
                "관심 있는 제안이 있다면 가격표나 계약서에서 비용과 적용 조건을 찾아 적어 보세요. 확인하지 못한 항목은 따로 표시해 보세요.",
                "이 제안에서 금액이나 적용 조건이 아직 분명하지 않은 항목은 무엇인가요?",
                "금액이나 적용 조건을 확인할 자료 한 가지를 골라 보세요.");
    }

    static RoleText reconnectionRole(Role role) {
        return switch (role) {
            case TODAY -> new RoleText("오늘의 카드",
                    "상대가 직접 밝힌 연락 범위와 내가 바라는 것을 구분해 보는 자리예요.",
                    "이미 들은 말과 내 해석을 따로 적어 보세요. 상대가 요청한 거리를 존중하며 내 생활에서 챙길 일 하나를 골라 보세요.",
                    "상대에게 연락하지 않고 오늘 챙길 수 있는 일은 무엇인가요?",
                    "내 일정에서 혼자 할 수 있는 일 하나를 정해 보세요.");
            case YEAR_THEME -> new RoleText("올해의 주제",
                    "지난 관계를 돌아볼 때 지키고 싶은 기준을 찾는 자리예요.",
                    "상대가 직접 밝힌 연락 범위와 내가 바라는 관계를 따로 적어 보세요.",
                    "상대가 직접 말한 의사와 내가 기대하는 점은 어떻게 다른가요?",
                    "이전 대화에서 확인한 내용과 내 바람을 두 줄로 나눠 적어 보세요.");
            case OPPORTUNITY -> new RoleText("열어볼 기회",
                    "이미 달라진 조건이 있다면 확인하고, 내 일상에서 살펴볼 선택을 찾는 자리예요.",
                    "기존의 대화나 기록에서 달라진 행동 또는 합의가 있는지 살펴보세요. 확인할 수 없는 부분은 비워 두세요.",
                    "이미 확인할 수 있는 변화는 무엇인가요?",
                    "이미 확인한 변화 하나를 적어 보세요. 떠오르는 변화가 없으면 지금 지킬 경계를 적어 보세요.");
            case ACTION_DIRECTION -> new RoleText("실천 방향",
                    "상대가 요청한 거리를 존중하면서 내 생활에서 정리할 일을 고르는 자리예요.",
                    "지금 확인된 합의와 여전히 남은 기대를 구분해 보세요. 상대에게 연락하지 않아도 정리할 수 있는 일을 살펴보세요.",
                    "연락을 하지 않고도 지금 정리할 수 있는 일은 무엇인가요?",
                    "상대에게 연락하지 않아도 할 수 있는 일 한 가지를 내 일정에 적어 보세요.");
            case PAST -> new RoleText("과거",
                    "이전 관계에서 직접 들은 말과 당시 내 바람을 구분해 보는 자리예요.",
                    "기억나는 대화에서 상대가 실제로 한 말과 그 말에 내가 붙였던 해석을 나눠 적어 보세요.",
                    "그때 실제로 확인한 사실과 내가 짐작한 부분은 각각 무엇이었나요?",
                    "이전 대화 한 장면을 골라 상대의 말과 내 해석을 따로 적어 보세요.");
            case PRESENT -> new RoleText("현재",
                    "끝난 약속과 요즘 내 생활에서 돌보고 싶은 일을 살피는 자리예요.",
                    "이미 끝났다고 받아들인 약속 하나를 떠올려 보세요. 그 약속과 별개로 지금 생활에서 돌볼 일 하나를 적어 보세요.",
                    "이전 관계의 약속을 돌아봤을 때 지금 내게 필요한 것은 무엇인가요?",
                    "끝난 약속 하나와 지금 챙기고 싶은 일 하나를 나눠 적어 보세요.");
            case RECURRING_PATTERN -> new RoleText("반복되는 패턴",
                    "연락이나 선물을 고민했던 순간에 내 기대가 되풀이됐는지 살피는 자리예요.",
                    "비슷한 마음이 들었던 두 장면에서 직접 확인한 동의와 내가 나누고 싶었던 마음을 따로 적어 보세요.",
                    "두 장면에서 내가 원한 것과 상대가 직접 동의한 것은 각각 무엇이었나요?",
                    "반복된 기대 한 가지와 그때 존중해야 했던 경계를 적어 보세요.");
            case PERSONAL_STRENGTH -> new RoleText("내가 가진 힘",
                    "이전 관계와 별개로 이미 내 생활을 지탱해 준 자원을 돌아보는 자리예요.",
                    "마음이 복잡했던 날 도움이 됐던 일상 습관이나 주변의 도움을 떠올려 보세요.",
                    "내 일상을 지키는 데 실제로 도움이 됐던 일은 무엇인가요?",
                    "도움이 된 습관이나 지지 자원 한 가지를 적어 보세요.");
            case FUTURE_DIRECTION -> new RoleText("앞으로의 방향",
                    "이미 확인한 합의와 내 기대를 나눈 뒤, 상대에게 연락하지 않고도 할 수 있는 선택을 정하는 자리예요.",
                    "상대가 밝힌 연락 범위를 존중하면서 지금 내 일상에서 정리하고 싶은 일을 떠올려 보세요.",
                    "상대의 답을 기다리는 것과 별개로 이번 주에 정리하고 싶은 일은 무엇인가요?",
                    "상대에게 연락하지 않아도 할 수 있는 일 하나를 골라 이번 주에 할 시간을 적어 보세요.");
        };
    }

    static Motif sign(Sign sign) {
        return switch (sign) {
            case ARIES -> new Motif("시작", "스스로 시작할 수 있는 첫 행동");
            case TAURUS -> new Motif("안정", "오래 유지할 수 있는 속도와 생활 조건");
            case GEMINI -> new Motif("대화", "질문을 바꿔 얻을 수 있는 정보");
            case CANCER -> new Motif("돌봄", "편안함을 유지하는 데 필요한 지원");
            case LEO -> new Motif("표현", "생각과 요구를 드러내는 방식");
            case VIRGO -> new Motif("정리", "관찰한 사실을 구체적으로 나누는 기준");
            case LIBRA -> new Motif("균형", "서로의 요구를 함께 확인하는 방법");
            case SCORPIO -> new Motif("경계", "신뢰를 위해 정해 둘 공유 범위");
            case SAGITTARIUS -> new Motif("탐색", "새로운 경험에서 배울 수 있는 것");
            case CAPRICORN -> new Motif("계획", "시간을 길게 두고 지킬 약속");
            case AQUARIUS -> new Motif("관점", "익숙한 방식 바깥에서 볼 수 있는 대안");
            case PISCES -> new Motif("공감", "내 감정과 상대의 말을 살펴볼 여유");
        };
    }

    static Motif phase(Phase phase) {
        return switch (phase) {
            case NEW_MOON -> new Motif("삭", "하루 동안 시험해 볼 의도를 하나 정하는 것");
            case WAXING_CRESCENT -> new Motif("초승달", "지금 할 수 있는 작은 첫 시도를 고르는 것");
            case FIRST_QUARTER -> new Motif("상현달", "망설이는 지점 하나를 골라 확인하는 것");
            case WAXING_GIBBOUS -> new Motif("차오르는 달", "이미 시작한 일의 세부 한 가지를 손보는 것");
            case FULL_MOON -> new Motif("보름달", "지금까지 확인한 사실을 펼쳐 놓고 우선순위를 점검하는 것");
            case WANING_GIBBOUS -> new Motif("기우는 달", "최근의 시도에서 남기고 싶은 점을 정리하는 것");
            case LAST_QUARTER -> new Motif("하현달", "시간과 에너지를 쓰는 일 중 한 가지를 덜어 내는 것");
            case WANING_CRESCENT -> new Motif("그믐달", "마무리할 일과 다음에 다시 볼 일을 구분하는 것");
        };
    }

    static String phaseFocus(Phase phase, ReadingTopic topic) {
        if (phase == Phase.NEW_MOON || phase == Phase.WAXING_CRESCENT) {
            return switch (topic) {
                case RECONNECTION -> "상대에게 연락하지 않고 내 생활에서 정리할 일을 하나 고르는 것";
                case MONEY -> "돈을 쓰거나 약속하기 전에 금액과 조건을 확인하는 것";
                default -> phase(phase).focus();
            };
        }
        return phase(phase).focus();
    }

    record RoleText(String label, String purpose, String example, String question, String action) {}
    record Motif(String label, String focus) {}
}
