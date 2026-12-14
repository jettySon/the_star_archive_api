# 0006 지식 릴리스 읽기

**결정일** 2026-12-08

점성술·타로 지식은 출판물의 서지와 위치, 프로젝트가 작성한 자기 성찰 문장, 상황별 제공 정책을 함께 보관한다. 천체의 수치 계산과 상징 해석은 서로 다른 근거를 사용한다.

## 조회 순서

1. MySQL 프로필에서 운영자가 선택한 버전을 기존 `knowledge_release` 등록부에서 조회한다. 버전은 하나를 명시하며 등록부의 상태가 `PUBLISHED`일 때만 파일 검증으로 진행한다.
2. 지정한 로컬 디렉터리의 `<version>.json`을 읽고 파일 전체의 SHA-256을 등록부와 비교한다. 오류, 중복 JSON 키, 버전 불일치가 있으면 조회할 수 없다.
3. JSON의 편집 승인, 이용권 검토, 사례 평가와 각각의 근거 참조를 확인한다. 작성자와 독립 감수자의 식별자는 서로 달라야 하며, 출처 ID·판본·위치와 카드별 두 방향 및 다섯 상황의 구조도 검증한다.
4. 같은 디렉터리에 선택 파일 `<version>.display-labels.json`가 있으면 표시 문구를 읽는다. 파일의 `releaseSha256`은 승인된 본 파일의 해시와 일치해야 한다. 카드·방향·태그 참조가 유효하고 같은 조합과 주제의 표시 규칙이 중복되지 않아야 한다.
5. `GET /api/v1/knowledge/release`는 버전·해시·공개용 본문을 반환한다. 활성 발행본이 없으면 404, 지정한 발행 자료나 등록부를 검증할 수 없으면 503을 반환한다. 상태 API는 `NOT_LOADED`, `PUBLISHED_AVAILABLE`, `UNAVAILABLE`로 보고한다.

아티팩트 구성은 `schemaVersion`, `version`, `review`, `content`다. `review`에는 `authorId`, `reviewerId`, `editorialDecision`(`APPROVED`), `rightsDecision`(`VERIFIED`), `caseEvaluation`(`PASSED`), `reviewReference`, `rightsReference`, `evaluationReference`, `discrepanciesReference`가 필요하다. 이 정보는 공개 응답에서 제외한다. 카드별 표시 문구 파일은 `schemaVersion`(1), `releaseSha256`, `labels` 배열로 구성한다. 각 규칙의 `cardId`, `orientation`, `tag`, `label`에 선택적으로 `topic`을 붙인다. 해당 주제 규칙을 전체 주제 규칙보다 먼저 적용한다. 운세 리딩은 카드의 첫 편집 태그와 일치한 문구를 사용하고, 규칙이 없으면 공통 표현을 사용한다. 지식 조회 응답에는 표시 규칙 목록을 싣지 않는다.

자동 검사는 기록의 구조와 파일 일치 여부를 확인한다. 권리 판단과 사례 감수는 실제 검토 기록을 작성한 사람이 책임진다. [구조 검증용 합성 예시](../../src/test/resources/knowledge/synthetic-reviewed.json)

카드의 다섯 상황은 연애, 재회, 직장, 금전, 인간관계다. `SPECIFIC`은 상황별 문장을 제공하고, `GENERAL_FALLBACK`은 카드의 기본 성찰로 대체하고, `UNSUPPORTED`는 해당 상황에서 생략하는 정책이다. 릴리스의 천체 규칙은 상징 해석의 근거로 쓰는 자료다.

## 실행과 검증

- 기본 프로필에서는 활성 발행 지식이 비어 있다. 승인된 아티팩트와 등록부가 준비된 경우 MySQL 프로필을 시작할 때 프로세스 환경에 `KNOWLEDGE_RELEASE_VERSION`과 `KNOWLEDGE_RELEASE_DIRECTORY`를 지정한다.
- `verify-db --offline`은 임시 MySQL과 합성 자료로 초안·검토·발행·폐기, 체크섬 불일치 및 HTTP 응답을 재현한다. 실제 카드 초안과 검토표는 로컬 검토 자료로 보관한다.
