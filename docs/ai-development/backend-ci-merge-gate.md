# Backend CI Branch 검증과 Merge Gate

> Status: DRAFT
> Owner: Backend
> Scope: GitHub Issue #8, #64

이 문서는 현재 Backend CI workflow와 dev/main ruleset 구성을 기록한다. 구현 판단은 Issue와 APPROVED 계약을 우선한다.

## Backend CI workflow

[Backend CI workflow](../../.github/workflows/backend-ci.yml)는 다음 event에서 검증한다.

| Event | 대상 | 동작 |
| --- | --- | --- |
| `pull_request` | base branch `dev`, `main` | workflow policy test를 실행하고, 관련 source/build/workflow 변경이면 `testFast`, `integrationTest`, `bootJar`, `verify` 실행 |
| `push` | `dev`, `main` | workflow policy test를 실행하고, 관련 source/build/workflow 변경이면 `testFast`, `integrationTest`, `bootJar`, `verify` 실행. `dev`는 이미지 변경이 있고 `verify`가 통과하면 `notify-iac`로 SHA를 전달 |
| `workflow_dispatch` | 실행자가 선택한 branch | 입력 없이 수동 verification 실행. 전체 `testFast`, `integrationTest`, `bootJar`, `verify` 실행 |

`dev`는 개발 통합·안정화 branch이며 `main`은 안정된 기준선이다. 배포는 `guardbench-iac`가 맡고([ADR 0004](https://github.com/haeinChoe/guardbench-iac/blob/dev/docs/decisions/0004-backend-deploy.md)), Backend CI는 `dev` push가 `verify`를 통과하면 commit SHA를 `deploy-backend.yml`에 알리기만 한다. PR, `main` push, `workflow_dispatch`에서는 호출하지 않는다.

Backend CI에는 AWS 권한(자격 증명·OIDC), `deploy` job, ECS/ECR 호출, worker image sync 경로가 없다. `notify-iac` 호출은 저장소 변수 `IAC_DEPLOY_ENABLED`가 `true`일 때만 켜고, 그 외에는 꺼 둔다.

변경 감지는 `src/`, Gradle build 설정, `qodana.yaml`, Backend CI workflow를 대상으로 한다. 관련 변경이 없으면 Gradle 검증은 생략하지만 `workflow_tests`는 실행된다. `notify-iac` 호출 대상은 이미지에 들어가는 파일(`src/main/`, `build.gradle`, `settings.gradle`, `gradle/`, `gradlew`)만 보므로 문서나 테스트만 바뀌면 호출하지 않는다. 수동 실행은 전체 검증을 수행한다. CI의 `verify`는 `testFast`, `integrationTest`, `bootJar`가 모두 성공해야 통과하며, `notify-iac` 실패는 `verify` 결과를 바꾸지 않는다. OpenAPI 명세는 별도 `OpenAPI contract` workflow가 검증한다.

## `notify-iac` 설정

| 종류 | 이름 | 값과 권한 | 용도 |
| --- | --- | --- | --- |
| Repository secret | `IAC_DISPATCH_TOKEN` | `haeinChoe/guardbench-iac`의 `Actions: write`만 가진 fine-grained PAT | `deploy-backend.yml` dispatch 호출 인증. 비어 있으면 안내 후 실패 |
| Repository variable | `IAC_DEPLOY_ENABLED` | `true`일 때만 실행 | dev 인프라가 없을 때 호출을 끄는 스위치 |

## Required check와 현재 ruleset

Actions UI의 check 이름은 `Backend CI / verify`이고 ruleset status context는 `verify`다. Repository의 `dev`와 `main` ruleset은 모두 PR과 `verify` required check를 적용한다. main ruleset을 갱신할 때 기존 PR 보호, 삭제 방지, non-fast-forward 방지 규칙을 유지했다.

## 검증 범위

- `scripts/test-backend-ci-branch-policy.sh`는 dev/main PR·push, 수동 검증 경로, `notify-iac` 조건과 대상 workflow, 배포 job 및 AWS 접근 부재, worker sync 비활성 상태를 검사한다.
- ECS 배포 전용 검증 스크립트는 현재 workflow에서 호출되지 않아 제거했다.
- PR check 실행에서 workflow policy test, `testFast`, `integrationTest`, `bootJar`, `verify`를 확인한다.

## 향후 배포

`dev` 배포 실행은 `guardbench-iac`가 맡는다. `main → staging` 배포가 필요해지면 별도 Issue로 정하며, Backend 저장소에는 계속 AWS 권한이나 ECS/ECR 배포 job을 두지 않는다.
