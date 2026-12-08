# 아키텍처

초기 배포 단위는 Spring Boot 애플리케이션 한 개다. 개발 단계부터 패키지의 의존성 방향을 테스트로 지킨다.

```text
adapter.web ──▶ application.port ──▶ domain
adapter.persistence / adapter.astronomy ──▶ application.port
ApiApplication: 실행과 구성
```

현재 `adapter.web`에는 환경 상태 API만 있다. `application.port`에는 EphemerisPort와 KnowledgeReleasePort의 계약만 있으며 구현체를 등록하지 않는다. `domain`의 CelestialPosition은 좌표 자료의 형식·범위만 검사한다. 좌표 범위 검사는 천체 계산의 정확도 검증이 아니다.

코어는 Spring, JDBC, JPA와 어댑터를 참조하지 않는다. 외부 IO는 나중에 어댑터로 추가한다. 합성 구현은 테스트 쪽에만 두고 실행 경로에 자동 연결하지 않는다. ArchUnit이 의존성 경계를 검사한다.

| 실행 프로필 | 역할 | DB |
| --- | --- | --- |
| standalone | 기본 로컬 서버·패키징 smoke | 사용하지 않음 |
| harness | 임시 포트의 자동 HTTP 검사 | 사용하지 않음 |
| mysql | 개발 MySQL 또는 Testcontainers 연결 | 실제 MySQL 사용 |

프로필은 하나씩 사용한다. DB 초기화는 Flyway만 담당한다. 현재 V1은 빈 knowledge_release 등록부와 기본 무결성 제약만 만든다. 해시 존재 제약은 출처·권리·2인 검토·사례 통과를 대신하지 않는다. 공개 릴리스 발행 기능을 만들 때 그 검증을 별도로 구현해야 한다.

초기 표준은 UTC와 UTF-8/utf8mb4다. API는 loopback에만 바인딩한다. 임의 출처에 CORS 권한을 부여하지 않는다. 프론트 연결 시 허용 origin과 개인정보 전송 범위를 별도 계약으로 정한다.
