# 운세별 가상 요청과 실제 응답

가상 카드 배치, 출생 천체 근거, 발행 지식 fixture로 HTTP 계약 테스트를 실행한 결과입니다. 오늘 운세의 달 위상과 애스펙트는 로컬 천체 엔진으로 계산했습니다. 세 사례는 첫 카드 `MA04 UPRIGHT`를 공유하며, 선택 순서상의 역할에 따라 해석이 달라집니다.

아래에서 응답의 카드 상세는 첫 자리만 발췌했습니다. 실제 응답의 `cards` 배열에는 선택한 모든 카드의 상세가 있으며, `evidence`, `sources`, `versions`, `reflections`도 함께 반환됩니다. 전체 HTTP 응답 JSON은 다음 명령으로 재현할 수 있습니다.

```bash
./scripts/harness.sh verify -Dtest=FortuneReadingContractTest \
  -Dstararchive.fortune.examples=harness/reports/fortune-examples
```

각 사례에서 먼저 `POST /api/v1/fortune-draw-sessions`를 호출하고 그 응답의 세션 ID로 `PUT /api/v1/fortune-draw-sessions/{sessionId}/selection`을 호출합니다. 문서의 UUID는 고정 테스트 세션을 가리킵니다. 일반 호출에서는 실제 생성된 세션 ID를 사용합니다.

## 오늘의 운세

세션 생성 `{"fortuneType": "DAILY"}` · 선택 확정 `{"positions": [5]}`

선택 순서는 오늘의 카드입니다. UTC 4월 8일 18:21은 KST 4월 9일입니다. 삭 위상과 출생 달 합이 근거로 연결됩니다.

`POST /api/v1/fortune-readings` 요청

```json
{
  "at": "2024-04-08T18:21:00Z",
  "requestId": "00000000-0000-4000-8000-000000000011",
  "natal": {
    "moonLongitudeDeg": 19.0,
    "sunSign": "VIRGO"
  },
  "drawSessionId": "00000000-0000-4000-8000-000000000001"
}
```

응답 발췌

```json
{
  "fortuneType": "DAILY",
  "period": {
    "label": "오늘의 운세",
    "startDate": "2024-04-09",
    "endDate": "2024-04-09",
    "timeZone": "Asia/Seoul",
    "referenceAt": "2024-04-08T18:21:00Z"
  },
  "summary": {
    "text": "기준일은 2024-04-09 (KST)예요. ‘관찰’에 주목해 보세요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT"
    ]
  },
  "cards": [
    {
      "role": "TODAY",
      "roleLabel": "오늘의 카드",
      "card": {
        "position": 5,
        "cardId": "MA04",
        "orientation": "UPRIGHT"
      },
      "interpretationPolicy": "GENERAL",
      "symbolism": "왕좌의 인물은 계획을 받쳐 주는 질서와 책임을 떠올리게 해요.",
      "roleMeaning": "오늘 무엇에 먼저 주의를 줄지 가늠하는 자리예요. ‘관찰’에 담긴 의미를 오늘의 일정과 대화에서 눈여겨보세요.",
      "lifeExample": "일정을 시작하기 전에 한 가지 우선순위를 정해 보세요. 중간에 계획이 바뀌면 어떤 이유로 바꾸는지 한 줄 적어 보세요.",
      "celestialConnections": [
        {
          "text": "출생 태양의 상징과 오늘의 카드 자리는 ‘관찰’에서 만나요. 무엇을 관찰했고 무엇을 추측했는지 나누어 적어 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "ASTROLOGY:fixture-virgo"
          ]
        },
        {
          "text": "출생 달에서 가져온 성찰 단서예요. 마음이 편했던 장면을 떠올리고 ‘스스로 시작할 수 있는 첫 행동’에 주목해 보세요. 이 단서를 ‘관찰’에 관해 생각해 볼 만한 구체적인 장면에 비춰 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "LOCAL:NATAL_MOON.ARIES"
          ]
        },
        {
          "text": "해당 시점의 달 위상의 상징과 오늘의 카드 자리는 ‘실행’에서 만나요. 부담 없이 한 번 시도할 일을 하나 정해 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "ASTROLOGY:fixture-new-moon"
          ]
        },
        {
          "text": "오늘 달과 출생 달의 애스펙트의 상징과 오늘의 카드 자리는 ‘관찰’에서 만나요. 오늘 느낀 요구와 평소 익숙한 대응이 만난 순간을 돌아보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "ASTROLOGY:fixture-moon-conjunction"
          ]
        }
      ],
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "synthesis": {
    "text": "삭의 상징을 오늘의 카드가 건넨 ‘관찰’에 비춰 보세요. 부담 없이 한 번 시도할 일을 하나 정해 보세요. 그 일을 해볼 때 ‘관찰’에 관해 무엇을 새로 확인할 수 있을지 생각해 보세요. 오늘 밤, 이 초점이 실제 선택에서 언제 도움이 됐는지 한 줄 남겨 보세요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT",
      "ASTROLOGY:fixture-new-moon"
    ]
  },
  "reflections": [
    {
      "role": "TODAY",
      "question": "‘관찰’에 관해 떠오르는 장면을 생각해 보세요. 오늘 이 단서가 드러날 만한 순간은 언제인가요?",
      "action": "그 순간까지 확인할 기준을 한 줄 적어 보세요.",
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "limitations": []
}
```

## 2027 신년운세

세션 생성 `{"fortuneType": "NEW_YEAR_2027"}` · 선택 확정 `{"positions": [5, 3, 2]}`

선택 순서는 올해의 주제, 열어볼 기회, 실천 방향입니다. 기준 시각에 관계없이 대상 기간은 2027년입니다. 출생 달은 별자리만 사용합니다.

`POST /api/v1/fortune-readings` 요청

```json
{
  "at": "2024-04-08T18:21:00Z",
  "requestId": "00000000-0000-4000-8000-000000000012",
  "natal": {
    "sunSign": "VIRGO",
    "moonSign": "CANCER"
  },
  "drawSessionId": "00000000-0000-4000-8000-000000000002"
}
```

응답 발췌

```json
{
  "fortuneType": "NEW_YEAR_2027",
  "period": {
    "label": "2027 신년운세",
    "startDate": "2027-01-01",
    "endDate": "2027-12-31",
    "timeZone": "Asia/Seoul",
    "referenceAt": null
  },
  "summary": {
    "text": "2027년 한 해의 선택을 살펴봐요. ‘관찰’에 주목해 보세요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT",
      "TAROT:MA02:UPRIGHT"
    ]
  },
  "cards": [
    {
      "role": "YEAR_THEME",
      "roleLabel": "올해의 주제",
      "card": {
        "position": 5,
        "cardId": "MA04",
        "orientation": "UPRIGHT"
      },
      "interpretationPolicy": "GENERAL",
      "symbolism": "왕좌의 인물은 계획을 받쳐 주는 질서와 책임을 떠올리게 해요.",
      "roleMeaning": "2027년 여러 선택에 두루 써 볼 기준을 찾는 자리예요. ‘관찰’에 담긴 의미가 중요한 순간을 분기마다 어떻게 알아볼지 생각해 보세요.",
      "lifeExample": "연간 목표를 고를 때 시간과 관심을 어디에 남기고 싶은지 비교해 보세요. 비슷한 선택이 쌓이면 분기마다 기준을 다시 점검해 보세요.",
      "celestialConnections": [
        {
          "text": "출생 태양의 상징과 올해의 주제 자리는 ‘관찰’에서 만나요. 무엇을 관찰했고 무엇을 추측했는지 나누어 적어 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "ASTROLOGY:fixture-virgo"
          ]
        },
        {
          "text": "출생 달에서 가져온 성찰 단서예요. 마음이 편했던 장면을 떠올리고 ‘편안함을 유지하는 데 필요한 지원’에 주목해 보세요. 이 단서를 ‘관찰’에 관해 생각해 볼 만한 구체적인 장면에 비춰 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "LOCAL:NATAL_MOON.CANCER"
          ]
        }
      ],
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "synthesis": {
    "text": "‘올해의 주제’ 자리에선 실행, ‘열어볼 기회’ 자리에선 보류에 무게가 실려요. 두 단서 사이에 긴장이 보여요. 여러 카드에 나타난 ‘관찰’도 함께 살펴보세요. 같은 상황에서 두 단서를 적용할 조건을 각각 적어 보면 어떤 선택에 더 준비가 필요한지 가늠할 수 있어요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT",
      "TAROT:MA02:UPRIGHT"
    ]
  },
  "reflections": [
    {
      "role": "YEAR_THEME",
      "question": "‘관찰’에 관해 떠오르는 장면을 생각해 보세요. 2027년에 여러 번 마주쳐도 지키고 싶은 기준은 무엇인가요?",
      "action": "새해 목표 중 하나를 골라 그 기준을 문장으로 적어 보세요.",
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "limitations": []
}
```

## 내 운세 총합

세션 생성 `{"fortuneType": "LIFE_OVERVIEW"}` · 선택 확정 `{"positions": [5, 3, 2, 4, 1]}`

선택 순서는 과거, 현재, 반복되는 패턴, 내가 가진 힘, 앞으로의 방향입니다. 출생 시각 미상 사례라 출생 태양만 사용합니다. 현재 자리는 요즘의 실제 경험을 돌아봅니다.

`POST /api/v1/fortune-readings` 요청

```json
{
  "at": "2024-04-08T18:21:00Z",
  "requestId": "00000000-0000-4000-8000-000000000013",
  "natal": {
    "sunSign": "VIRGO"
  },
  "drawSessionId": "00000000-0000-4000-8000-000000000003"
}
```

응답 발췌

```json
{
  "fortuneType": "LIFE_OVERVIEW",
  "period": {
    "label": "내 운세 총합",
    "startDate": null,
    "endDate": null,
    "timeZone": null,
    "referenceAt": null
  },
  "summary": {
    "text": "지나온 경험부터 앞으로의 선택까지 살펴봐요. ‘관찰’에 주목해 보세요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT",
      "TAROT:MA02:UPRIGHT"
    ]
  },
  "cards": [
    {
      "role": "PAST",
      "roleLabel": "과거",
      "card": {
        "position": 5,
        "cardId": "MA04",
        "orientation": "UPRIGHT"
      },
      "interpretationPolicy": "GENERAL",
      "symbolism": "왕좌의 인물은 계획을 받쳐 주는 질서와 책임을 떠올리게 해요.",
      "roleMeaning": "이미 지나간 선택과 그때 가지고 있던 정보가 남긴 영향을 살피는 자리예요. ‘관찰’에 담긴 의미가 기억에 남는 결정에 어떤 영향을 주었는지 그때의 조건과 함께 돌아보세요.",
      "lifeExample": "이전 결정을 하나 떠올리고 당시 알고 있던 사실과 뒤늦게 알게 된 사실을 나눠 적어 보세요. 같은 상황에 놓인 친한 사람에게 어떻게 말해 줄지도 생각해 보세요.",
      "celestialConnections": [
        {
          "text": "출생 태양의 상징과 과거 자리는 ‘관찰’에서 만나요. 무엇을 관찰했고 무엇을 추측했는지 나누어 적어 보세요.",
          "evidenceIds": [
            "TAROT:MA04:UPRIGHT",
            "ASTROLOGY:fixture-virgo"
          ]
        }
      ],
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "synthesis": {
    "text": "‘과거’ 자리에선 실행, ‘현재’ 자리에선 보류에 무게가 실려요. 두 단서 사이에 긴장이 보여요. 여러 카드에 나타난 ‘관찰’도 함께 살펴보세요. 같은 상황에서 두 단서를 적용할 조건을 각각 적어 보면 어떤 선택에 더 준비가 필요한지 가늠할 수 있어요.",
    "evidenceIds": [
      "TAROT:MA04:UPRIGHT",
      "TAROT:MA02:UPRIGHT"
    ]
  },
  "reflections": [
    {
      "role": "PAST",
      "question": "‘관찰’에 관해 떠오르는 장면을 생각해 보세요. 그때의 선택에서 지금까지 가져온 것은 무엇인가요?",
      "action": "기억에 남는 장면 하나에 당시 상황과 내가 한 선택을 두 줄로 적어 보세요.",
      "evidenceIds": [
        "TAROT:MA04:UPRIGHT"
      ]
    }
  ],
  "limitations": [
    "BIRTH_TIME_NOT_PROVIDED"
  ]
}
```

## 세 사례에서 사용한 천체 근거

| 사례 | 출생 근거 | 해당 리딩 시각에서 계산한 근거 |
| --- | --- | --- |
| 오늘 | 태양 처녀자리, 달 양자리 | 삭 `NEW_MOON`, 출생 달과 합 `CONJUNCTION` (오브 약 0.402°) |
| 2027 신년 | 태양 처녀자리, 달 게자리 | 달 위상과 애스펙트 필드 모두 `null` |
| 총운 | 태양 처녀자리 | 달 위상과 애스펙트 필드 모두 `null`. 출생 달도 생략 |

## 근거를 연결하는 방법

첫 카드의 `TAROT:MA04:UPRIGHT`로 `evidence`를 찾으면 가상 판본의 문헌 위치가 나옵니다. 이 사례의 카드 지식 버전은 `synthetic-fortune-v1`입니다. 출생 태양 연결에 등장하는 `ASTROLOGY:fixture-virgo`의 `factIds`는 `celestial.natal`의 `FACT:NATAL:SUN`을 가리킵니다. 오늘 사례의 `ASTROLOGY:fixture-new-moon` 및 `ASTROLOGY:fixture-moon-conjunction`은 각각 현재 달 위상과 출생 달 비교 결과를 가리킵니다.

[전체 HTTP 계약](../api-contract.yaml) · [화면 연동과 근거 정책](../decisions/0010-fortune-readings.md)
