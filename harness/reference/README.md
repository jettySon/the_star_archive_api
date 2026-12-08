# 독립 기준 자료

`horizons/`에는 NASA/JPL Horizons에서 받은 지구 중심 태양·달·수성 좌표를 보관한다. `requests.json`에 요청 URL과 매개변수, 취득 시각, 응답 서명 및 각 원본 JSON의 SHA-256이 있다. 응답 본문에는 DE441, 지구 방향 자료 버전, 시각과 좌표 정의가 기록돼 있다. `horizons/sky-pilot/`에는 지원 기간 시작·종료 부근과 중간 시각을 포함하는 추가 표본 54개와 별도 요청 기록이 있다. 각 응답의 `$$SOE`부터 `$$EOE`까지가 시험에 사용하는 관측자 표다.

`./scripts/harness.sh verify`는 고정 파일에서 기준값을 읽어 Java 계산 결과와 비교한다. Maven 의존성이 준비되어 있다면 `./scripts/harness.sh verify --offline`으로 재현할 수 있다. JPL 자료는 명시적인 기준 자료 갱신 작업으로 취득한다. [초기 비교](../../docs/decisions/0002-ephemeris-validation.md) · [시범 API 검증](../../docs/decisions/0003-sky-api-pilot.md) · [JPL Horizons API](https://ssd-api.jpl.nasa.gov/doc/horizons.html)

`lunar/`에는 미국 해군천문대의 주요 달 위상 시각 24개와 JPL Horizons의 지구 중심 조명 비율 18개를 보관한다. 같은 폴더의 요청 목록에 수집 시각, 출처, API 버전, SHA-256을 기록했다. [달 위상 검증 범위](../../docs/decisions/0005-lunar-phase-and-transits.md) · [미국 해군천문대](https://aa.usno.navy.mil/data/MoonPhases)

점성술·타로 지식의 검토에는 판본·페이지·권리 범위·작성자 외 검토자·불일치 해결·발행 버전이 필요하다. 천체 좌표 비교는 수치 계산에 한정된다.
