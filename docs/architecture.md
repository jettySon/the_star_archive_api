# 아키텍처

초기 배포 단위는 Spring Boot 애플리케이션 한 개다. 개발 단계부터 패키지의 의존성 방향을 테스트로 지킨다.

```text
adapter.web ──▶ application.port ──▶ domain
adapter.persistence / adapter.astronomy ──▶ application.port
adapter.web ──▶ application.chart ──▶ application.port
adapter.web ──▶ application.draw ──▶ application.port
adapter.draw ──▶ application.port
adapter.web ──▶ application.reading ──▶ application.port
adapter.reading ──▶ application.port
ApiApplication: 실행과 구성
```

`adapter.web`의 천체 조회 컨트롤러는 EphemerisPort로 조회한다. Astronomy Engine과 시간계 근사는 `adapter.astronomy`에서 다루며, 지원 범위와 계산 메타데이터는 포트에서 제공한다. 출생 차트 미리보기는 application.chart에서 지역 시간대를 UTC로 해석한 뒤 같은 포트로 계산한다. KnowledgeReleasePort는 MySQL의 발행 등록부와 검토 기록이 포함된 로컬 JSON을 검증한 뒤 공개용 내용을 반환한다.

리딩은 천체·차트·확정 카드와 발행 지식 포트를 사용해 근거와 한국어 결과를 만들고, 세션 기간에만 메모리 스냅샷을 둔다. 코어는 순수 Java로 유지한다. ArchUnit은 코어의 의존성 방향과 Astronomy Engine 참조가 계산 어댑터에 한정되는지를 검사한다. JPL 응답은 테스트의 고정 비교 자료로 사용한다.

| 실행 프로필 | 역할 | DB |
| --- | --- | --- |
| standalone | 기본 로컬 서버·패키징 smoke | 사용하지 않음 |
| harness | 임시 포트의 자동 HTTP 검사 | 사용하지 않음 |
| mysql | 개발 MySQL 또는 Testcontainers 연결 | 실제 MySQL 사용 |

프로필은 하나씩 사용한다. DB 초기화는 Flyway만 담당한다. 현재 V1은 빈 knowledge_release 등록부와 기본 무결성 제약만 만든다. 해시 존재 제약은 출처·권리·2인 검토·사례 통과를 대신하지 않는다. 발행 지식 조회는 등록부 상태, 파일 해시, 검토 기록과 출처 참조를 함께 검사한다. V2는 타로 선택 세션의 만료, 고정 덱과 선택 위치를 저장한다. [지식 조회 조건](decisions/0006-knowledge-release-read.md) · [타로 세션 계약](decisions/0007-one-card-draw.md)

초기 표준은 UTC와 UTF-8/utf8mb4다. API는 loopback에만 바인딩한다. 임의 출처에 CORS 권한을 부여하지 않는다. 프론트 연결 시 허용 origin과 개인정보 전송 범위를 별도 계약으로 정한다.
