# Architecture Decision Records

> Status: APPROVED
> Owner: Team
> Last reviewed: 2026-11-22
> Canonical source: GitHub
> Origin: 없음

공개 API, DB, 의존성, 아키텍처 경계 또는 되돌리기 어려운 선택은 ADR로 남긴다. 모든 ADR을 순서대로 읽지 말고 아래 표에서 현재 작업에 필요한 문서부터 찾는다.

## 작업별 라우팅

`필수`만 먼저 읽고, 변경 범위가 조건에 해당할 때만 `조건부 추가`를 읽는다. 현재 Issue가 별도의 관련 ADR을 지정하면 함께 확인한다.

| 작업 | 필수 | 조건부 추가 |
| --- | --- | --- |
| 도메인 타입 소유권, 기본 Aggregate, 패키지 의존 방향 | [ADR 0001](0001-domain-type-ownership-and-aggregate-boundaries.md), [ADR 0006](0006-independent-domain-contract-boundaries.md) | 실행·평가 결과 경계도 바꾸면 [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), 최종화 경계도 바꾸면 [ADR 0004](0004-testrun-finalization-atomicity.md) |
| PostgreSQL, JPA, Flyway, 물리 스키마 | [ADR 0002](0002-postgresql-persistence-contract.md), [ADR 0006](0006-independent-domain-contract-boundaries.md) | 결과 테이블과 Repository 매핑은 [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), 최종화 제약은 [ADR 0004](0004-testrun-finalization-atomicity.md), Outbox·idempotency·claim DDL은 [ADR 0008](0008-async-testrun-persistence-contract.md) |
| TestSuite/TestCase 영구 삭제와 historical identity | [ADR 0012](0012-testdefinition-hard-delete-and-historical-identity.md), [ADR 0002](0002-postgresql-persistence-contract.md) | Domain·Port 경계를 바꾸면 [ADR 0001](0001-domain-type-ownership-and-aggregate-boundaries.md)과 [ADR 0006](0006-independent-domain-contract-boundaries.md) |
| TestRun Target HTTP 입력 | [ADR 0010](0010-single-target-test-run-model.md), [API 안내](../api/README.md) | 접수+Outbox 원자 저장은 ADR 0005와 ADR 0008을 추가한다. |
| HTTP 표준 오류 응답과 공통 Envelope | [ADR 0014](0014-http-standard-error-envelope.md), [애플리케이션 오류](../conventions/application-errors.md) | 개별 API Operation 계약을 바꾸면 [OpenAPI](../api/openapi.yaml)를 추가한다. |
| AI Application Target, Response Behavior Classifier, Quality Gate와 Regression 역할 | [ADR 0013](0013-response-behavior-classifier.md) | 현재 API·DB 구현 확인은 [API 안내](../api/README.md)와 [TestRun Persistence 인덱스](../architecture/testrun-persistence.md)를 추가한다. |
| Quality Gate 지표, 판정 반영 정책과 판정 규칙 | [ADR 0018](0018-flexible-quality-gate.md) | 저장·최종화를 바꾸면 [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), [ADR 0004](0004-testrun-finalization-atomicity.md) |
| TestExecution·SnapshotEvaluation·QualityGateResult Aggregate와 write-side Repository | [ADR 0001](0001-domain-type-ownership-and-aggregate-boundaries.md), [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), [ADR 0006](0006-independent-domain-contract-boundaries.md) | 물리 매핑은 [ADR 0002](0002-postgresql-persistence-contract.md), TestRun 최종화는 [ADR 0004](0004-testrun-finalization-atomicity.md), Worker 중복 처리는 [ADR 0005](0005-async-test-run-execution-contract.md) |
| TestRun `FINISHED` 전환과 Quality Gate 원자 저장 | [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), [ADR 0004](0004-testrun-finalization-atomicity.md), [ADR 0006](0006-independent-domain-contract-boundaries.md) | PostgreSQL 제약은 [ADR 0002](0002-postgresql-persistence-contract.md), Worker 선점·잠금/CAS·retry는 [ADR 0005](0005-async-test-run-execution-contract.md) |
| Context 간 Port, Integration Adapter, 로컬 ID·VO와 Java 타입 격리 | [ADR 0006](0006-independent-domain-contract-boundaries.md) | Aggregate 저장 경계는 [ADR 0001](0001-domain-type-ownership-and-aggregate-boundaries.md)과 [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), 최종화는 [ADR 0004](0004-testrun-finalization-atomicity.md) |
| Worker 선점, 동시 실행, 잠금/CAS, retry·timeout | [ADR 0005](0005-async-test-run-execution-contract.md), [ADR 0006](0006-independent-domain-contract-boundaries.md) | 결과 저장 경계는 [ADR 0003](0003-result-aggregate-and-write-port-boundaries.md), 최종화 불변식은 [ADR 0004](0004-testrun-finalization-atomicity.md), 물리 스키마는 [ADR 0002](0002-postgresql-persistence-contract.md), claim·Outbox 물리 저장은 [ADR 0008](0008-async-testrun-persistence-contract.md) |
| Application Target 응답 관측 값, 측정 한도, Run 관측 요약 | [ADR 0019](0019-target-observation-statistics.md) | 시간 예산을 바꾸면 [ADR 0005](0005-async-test-run-execution-contract.md) |
| SQS 통합 테스트 에뮬레이터, 테스트용 visibility·lease 시간 설정 | [ADR 0015](0015-floci-sqs-test-emulator.md) | retry·timeout 계약 자체를 바꾸면 [ADR 0005](0005-async-test-run-execution-contract.md) |
| 성능 테스트 유형, 단계형 workload, 단일 실행 계획, 실패 진단 | [ADR 0016](0016-performance-experiment-plan.md), [ADR 0017](0017-performance-runner-infrastructure-boundary.md) | 실행 방법과 산출물 상세는 [성능 테스트](../performance-testing.md)를 추가한다. |

## 성능 테스트 실행 계약

[ADR 0016](0016-performance-experiment-plan.md)은 테스트 유형(`SMOKE`/`STRESS`/`SOAK`), 단계형 workload와 `C` 의미, 단일 실행 계획 및 실패 진단 자료(`failure.json`) 계약을 정한다.

[ADR 0017](0017-performance-runner-infrastructure-boundary.md)은 Backend Runner와 인프라의 소유권 경계, CLI 입력·결과 계약을 정한다. 인프라 관련 범위는 ADR 0017이 소유한다.

## 비동기 TestRun 계약 맵

[비동기 TestRun 계약 맵](../contracts/README.md)은 비동기 실행 관련 계약 키를 Primary contract와 필수 보조 참조로 연결한다. 이 인덱스는 탐색 보조물일 뿐 ADR을 대체하거나 새 DB 제약을 정하지 않는다.

## 결정 관계

```text
ADR 0001  기본 타입 소유권·Aggregate·의존 방향
├─ ADR 0003  실행·평가 결과 저장 경계를 구체화
│  └─ ADR 0004  TestRun 최종화 트랜잭션을 구체화
└─ ADR 0002  현재 Domain 경계를 PostgreSQL 물리 구조에 매핑

ADR 0005  비동기 실행·Worker·메시지 계약
└─ ADR 0008  Outbox·claim·HTTP Idempotency 물리 계약

ADR 0009  TestCase 논리 삭제 동시성 계약
└─ ADR 0012  TestSuite/TestCase 영구 삭제와 historical identity로 대체

ADR 0010  TestRun 단일 HTTP Target 실행 모델
└─ ADR 0013  Response Behavior Classifier 실행, Quality Gate와 Regression 역할
   ├─ ADR 0018  Quality Gate 지표 선택형 판정과 응답 수신률
   └─ ADR 0019  사용자 서비스 응답 관측 통계와 측정 한도

ADR 0014  HTTP 표준 오류 응답을 GuardBench Envelope로 통일

ADR 0015  SQS 통합 테스트 에뮬레이터를 Floci로 교체

ADR 0016  성능 실험 테스트 유형, 단계형 workload와 실패 진단 계약
└─ ADR 0017  Backend Runner와 인프라의 경계

ADR 0006  Context 간 Java 타입 공유와 직접 의존을 제한
```

현재 TestRun 실행 모델은 ADR 0010, Target/classifier 역할과 Regression은 ADR 0013을 사용한다. 결과 저장 경계는 ADR 0003, 최종화 원자성은 ADR 0004, claim·Outbox·HTTP Idempotency 기술 보장은 ADR 0008, Context 간 타입 격리는 ADR 0006을 따른다.

## 상태와 작성

- 문서 `Status: APPROVED`와 `ADR Status: ACCEPTED`가 모두 확인된 결정만 구현 근거로 사용한다.
- `DRAFT` 또는 `PROPOSED`는 검토 자료다. 해석에 따라 공개 동작이 달라지면 구현을 중단하고 Issue에 미결정을 기록한다.
- `SUPERSEDED`는 대체 ADR을 찾는 용도로만 읽고 현재 계약으로 사용하지 않는다.
- `REJECTED`는 선택하지 않은 결정이며 구현 근거가 아니다.
- 승인된 ADR을 바꾸려면 현재 ground truth와의 정합성을 유지하고 관련 Issue/PR에 변경 이유를 기록한다.
- 새 ADR 파일은 `NNNN-short-title.md` 형식으로 순번을 붙이고 [template.md](template.md)를 복사한다.
