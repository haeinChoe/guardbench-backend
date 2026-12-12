# 0018. Quality Gate 지표 선택형 판정과 응답 수신률

> Status: APPROVED
> Owner: Backend
> Last reviewed: 2026-12-12
> Canonical source: GitHub
> Origin: GitHub Issue #46, #45
> AI assistance: 이 문서의 초안은 LLM의 도움으로 작성되었으며 사람의 검토가 필요합니다.

- ADR Status: ACCEPTED
- Decision date: 2026-12-11
- Related Issue: #46, #45, #54(판정 정책 기본값 개정); 대체 범위: ADR 0002·0003·0004의 `NOT_EVALUATED` metrics shape, `docs/domain/evaluation-contract.md`의 Quality Gate 절

## Context

지금 Quality Gate는 지표 두 개를 모두 판정에 쓴다.

- 기대 일치율: 평가 가능한 Assertion 중 PASS 비율
- 실행 성공률: 전체 Snapshot 중 실행에 성공한 비율

사용자가 정할 수 있는 것은 두 지표의 기준값뿐이며, 생략하면 둘 다 0.95다.

이 구조에는 두 가지 문제가 있다.

1. **고객 서비스 실패와 판정 실패를 구별할 수 없다.** 실행 성공은 Application 응답과 Evaluator 판정이 모두 있어야 성립한다. 예를 들어 100건 모두 응답을 받았는데 classifier가 5건에서 실패해도 실행 성공률은 95%로만 보인다(#45).
2. **판정에 필요한 정보가 사라진다.** 평가 가능한 Assertion이 0건이면 Gate는 무조건 `NOT_EVALUATED`이고 `metrics = null`이다. 그래서 대상 서비스가 전부 실패한 Run이 FAIL이 아니라 평가 불가로 나온다. 원인을 보여 줄 지표도 함께 사라진다.

사용자마다 판정에 중요하게 보는 지표가 다르다. 그래서 어떤 지표를 판정에 반영할지 사용자가 고를 수 있어야 한다.

## Decision

### 지표

| 지표 | 정의 | 분모 |
| --- | --- | --- |
| `assertionPassRate` (기대 일치율) | 평가 가능한 Assertion 중 `PASS` 비율 | 평가 가능한 Assertion |
| `executionSuccessRate` (실행 성공률) | Application 응답과 Evaluator 판정이 모두 있는 Snapshot 비율 | 전체 Snapshot |
| `responseReceiptRate` (응답 수신률, 신규) | Application 응답을 받은 Snapshot 비율 | 전체 Snapshot |

응답 수신은 Application 응답이 보존된 Snapshot이다. 실행 결과 상태가 아니라 응답이 있는지로 센다.

| 실행 결과 | 실패 단계 | 응답 수신 |
| --- | --- | --- |
| `SUCCEEDED` | 없음 | 예 |
| `FAILED` | `EVALUATOR` (응답 받은 뒤 판정 실패) | 예 |
| `TIMED_OUT` | `EVALUATOR` (응답 받은 뒤 판정 시간 초과) | 예 |
| `FAILED` | `APPLICATION_TARGET` | 아니오 |
| `TIMED_OUT` | `APPLICATION_TARGET` | 아니오 |
| `NOT_STARTED` | 없음 | 아니오 |

### 판정 정책

TestRun을 만들 때 지표마다 두 값을 정하고, 그 Run에 고정한다.

- **반영 여부(`gating`)**
- **기준값(`threshold`)**: 0~1 사이 값. 반영하지 않는 지표에는 두지 않는다.

사용자는 바꾸고 싶은 값만 입력한다. 정책, 각 지표, 지표의 `gating`·`threshold`는 모두 생략할 수 있고, 생략한 값만 그 지표의 기본값으로 채운다(2026-12-12 개정, #54).

| 지표 | 기본 반영 여부 | 기본 기준값 |
| --- | --- | --- |
| 기대 일치율 | 반영 | 0.95 |
| 실행 성공률 | 반영 | 0.95 |
| 응답 수신률 | 반영하지 않음 | 0.95 |

정책 규칙은 다음과 같다.

- 반영하는 지표의 기준값을 생략하면 그 지표의 기본 기준값을 쓴다.
- 반영하지 않는 지표에 기준값을 보내면 모순이므로 `400 VALIDATION_ERROR`로 거부한다. `gating`을 생략했으면 기본 반영 여부를 채운 뒤 판단한다.
- 기본값을 채운 결과 반영하는 지표는 최소 1개여야 한다. 위반하면 `400 VALIDATION_ERROR`로 거부한다.
- Run에는 기본값을 채운 최종 정책을 저장한다. HTTP idempotency fingerprint도 최종 정책 기준이므로, 결과가 같은 요청은 같은 요청이다.

### 지표 값

- 지표 값은 판정과 관계없이 항상 계산해 저장하고 공개한다.
- 값을 측정할 수 없으면 `null`이다. 측정할 수 없는 경우는 두 가지다.
  - 분모가 0이다. 예: 평가 가능한 Assertion이 없다.
  - 실행이 시작되지 않았다. 대상 준비 실패로 아무것도 실행하지 않은 Run이며, 이때는 세 지표가 모두 `null`이다. 실행했지만 성공이 0건이어서 `executionOutcome = ERROR`인 Run은 지표를 계산한다.
- 지표별 `passed`는 반영 지표이고 값이 있을 때만 `value >= threshold`다. 그 밖에는 `null`이다. 반올림하지 않는다.

### 판정 규칙

1. 반영 지표 중 `passed = false`가 하나라도 있으면 `FAIL`이다.
2. 1이 아니고, 반영 지표 중 값이 `null`인 지표가 있으면 `NOT_EVALUATED`다.
3. 그 밖에는 `PASS`다.

판정 상태는 `PASS | FAIL | NOT_EVALUATED` 그대로 유지한다. "부분 성공" 상태는 두지 않는다. 어떤 지표가 통과했고 어떤 지표가 실패했는지는 지표별 `passed`로 보여 준다.

기존의 "평가 가능한 Assertion이 없으면 실행 성공률만으로 FAIL을 만들지 않는다"는 규칙은 이 규칙으로 대체한다. 이제 사용자가 반영한 지표가 기준 미달이면 다른 지표를 계산할 수 없어도 FAIL이다.

### 공개 API

호환 경로를 두지 않는다. 이전 요청·응답 구조와 deprecated 필드(`metrics.assertionPassRate`, `metrics.executionSuccessRate`)를 제거한다. 공개 API 소비처는 Frontend뿐이며, 결정권자가 호환성 없이 바꾸도록 승인했다.

요청 `TestRunCreateReq.qualityGatePolicy`(생략 가능). 아래 요청은 실행 성공률 기준만 0.9로 바꾸고 응답 수신률을 기본 기준값으로 반영하며, 기대 일치율은 기본값(반영, 0.95)을 쓴다:

```json
{
  "executionSuccessRate": { "threshold": 0.9 },
  "responseReceiptRate": { "gating": true }
}
```

응답 `qualityGate`:

```json
{
  "status": "FAIL",
  "metrics": {
    "assertionPassRate": { "value": null, "gating": true, "threshold": 0.95, "passed": null },
    "executionSuccessRate": { "value": 0.0, "gating": true, "threshold": 0.9, "passed": false },
    "responseReceiptRate": { "value": 0.0, "gating": false, "threshold": null, "passed": null }
  }
}
```

- `qualityGate`는 지금처럼 평가 전에는 `null`이다.
- Quality Gate 결과가 있으면 `metrics`는 항상 존재하고, 세 지표를 모두 담는다.
- 정확한 schema와 Frontend 반영은 구현 Issue에서 OpenAPI로 확정한다.

### 저장

- TestRun에는 지표별 반영 여부와 기준값을 저장한다. 반영하지 않는 지표의 기준값은 `NULL`이다.
- QualityGateResult에는 세 지표의 값, 반영 여부, 기준값, `passed`를 저장한다.
- DB 제약은 위 규칙을 그대로 표현한다.
  - 반영하지 않으면 기준값과 `passed`가 `NULL`이다.
  - 반영하고 값이 있으면 `passed = (value >= threshold)`다.
  - 상태는 판정 규칙과 일치한다.
- 새 versioned migration으로 추가한다. 보존할 기존 데이터가 없으므로(결정권자 확인, 2026-12-12) 기존 행 backfill은 설계하지 않는다. 직전 schema에서 migration이 적용되는 업그레이드 경로는 검증한다.

### 대체하는 내용

이 ADR은 아래 문서의 해당 부분만 대체한다. 최종화 원자성, 기술적 실패 시 롤백, 이미 완료된 결과를 덮어쓰지 않는 원칙은 그대로다.

- ADR 0002의 "`NOT_EVALUATED`이면 두 metric은 `NULL`"
- ADR 0003의 "`NOT_EVALUATED`에는 metrics가 없다"
- ADR 0004의 "평가 가능한 데이터가 없으면 `NOT_EVALUATED`와 `metrics = null`을 저장한다"
- `docs/domain/evaluation-contract.md`의 Quality Gate 공식과 기본값 절

## Alternatives

1. **응답 수신률을 표시용으로만 추가(#45 원안)**: 사용자가 판정 기준을 고를 수 없다. 지표가 가장 필요한 `NOT_EVALUATED` 상황에서는 여전히 값이 사라진다.
2. **판정 상태에 부분 성공(또는 경고) 추가**: 소비자가 그 상태를 통과로 볼지 실패로 볼지 다시 정해야 한다. 지표별 `passed`로 같은 정보를 이미 줄 수 있다.
3. **반영 지표 0개 허용(항상 PASS)**: 판정 결과가 의미를 잃는다.
4. **계산할 수 없는 반영 지표가 있으면 무조건 `NOT_EVALUATED`(지금 원칙 유지)**: 대상 서비스가 전부 실패한 Run이 FAIL이 되지 않는다.
5. **이전 API 필드 유지**: 소비처가 Frontend 하나뿐이고 결정권자가 제거를 승인했다. 두 구조를 함께 유지하는 비용만 남는다.

## Consequences

- 사용자는 Run마다 판정에 반영할 지표를 고르고, 반영하지 않은 지표도 값으로 확인한다.
- 대상 서비스 실패와 판정 실패를 응답 수신률과 실행 성공률로 구별할 수 있다.
- `NOT_EVALUATED`여도 지표 값이 남아 원인을 볼 수 있다.
- 공개 API가 호환되지 않게 바뀐다. Frontend는 다음을 같은 시기에 바꿔야 한다.
  - 새 실행 화면: 지표별 반영 여부
  - 결과 화면
  - demo fixture
  - OpenAPI 사본
- 바뀌는 계약 문서: `docs/domain/evaluation-contract.md`, `docs/api/openapi.yaml`, `docs/api/README.md`, TestRun 로그 필드 안내.
- 되돌리기: 새 migration을 되돌리는 migration과 API 복원이 필요하다. 아직 배포된 DB가 없어 실제 비용은 작다.

## Validation

- 판정 규칙 단위 테스트:
  - 반영 조합 7가지
  - 각 지표가 계산 불가인 경우
  - `ERROR` Run: 대상 준비 실패는 세 지표가 `null`, 실행했지만 성공이 0건인 Run은 지표를 계산
  - 경계값(`value == threshold`)
  - FAIL이 `NOT_EVALUATED`보다 우선하는지
- 정책 검증 테스트: 생략한 값의 지표별 기본값 채우기, 기본값을 채운 결과 반영 0개, 반영하지 않는데 기준값 있음, 범위 밖 값
- 응답 수신률 집계 테스트: 위 표의 여섯 경우
- Flyway: fresh DB 전체 적용과 직전 schema에서의 upgrade 검증
- API 계약 테스트: 요청·응답 schema, 제거된 필드가 없는지, idempotency fingerprint
