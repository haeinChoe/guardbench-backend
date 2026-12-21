#!/usr/bin/env bash

set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
backend_ci="$repo_root/.github/workflows/backend-ci.yml"
static_analysis="$repo_root/.github/workflows/static-analysis.yml"

require() {
  local file="$1"
  local pattern="$2"
  local description="$3"
  if ! tr -d '\r' < "$file" | grep -Eq -e "$pattern"; then
    echo "missing branch policy: $description" >&2
    exit 1
  fi
}

reject() {
  local file="$1"
  local pattern="$2"
  local description="$3"
  if tr -d '\r' < "$file" | grep -Eq -e "$pattern"; then
    echo "forbidden branch policy: $description" >&2
    exit 1
  fi
}

require "$backend_ci" '^  pull_request:$' 'pull_request trigger'
require "$backend_ci" '^    branches: \[dev, main\]$' 'PR verification on dev and main'
require "$backend_ci" '^  push:$' 'push trigger'
require "$backend_ci" '^    branches: \[dev, main\]$' 'verification on dev and main pushes'
require "$backend_ci" '^  workflow_dispatch:$' 'manual workflow trigger'
require "$backend_ci" "github\.event_name == 'workflow_dispatch'" 'manual verification path'
reject "$backend_ci" '^    inputs:' 'manual deployment inputs'
reject "$backend_ci" 'inputs\.' 'manual deployment input references'
require "$backend_ci" 'needs\.test_fast\.result' 'verify aggregates testFast'
require "$backend_ci" 'needs\.integration_test\.result' 'verify aggregates integrationTest'
require "$backend_ci" 'needs\.package\.result' 'verify aggregates bootJar'
require "$backend_ci" '^  notify-iac:$' 'notify-iac dispatch job'
require "$backend_ci" '^[[:space:]]*needs:[[:space:]]*\[changes,[[:space:]]*verify\]$' 'notify-iac depends on changes and verify'
require "$backend_ci" "^[[:space:]]+github\\.event_name == 'push' &&$" 'notify-iac runs only on push events'
require "$backend_ci" "^[[:space:]]+github\\.ref == 'refs/heads/dev' &&$" 'notify-iac runs only on dev branch'
require "$backend_ci" "^[[:space:]]+needs\\.changes\\.outputs\\.dispatch_required == 'true' &&$" 'notify-iac requires image-affecting changes'
require "$backend_ci" "^[[:space:]]+needs\\.verify\\.result == 'success' &&$" 'notify-iac runs only when verify succeeds'
require "$backend_ci" "^[[:space:]]+vars\\.IAC_DEPLOY_ENABLED == 'true'$" 'notify-iac requires IAC_DEPLOY_ENABLED variable'
require "$backend_ci" 'repos/haeinChoe/guardbench-iac/actions/workflows/deploy-backend\.yml/dispatches' 'notify-iac dispatches guardbench-iac deploy-backend workflow'
require "$backend_ci" 'uses:[[:space:]]*gradle/actions/setup-gradle@v6' 'backend-ci uses setup-gradle v6'
require "$backend_ci" "cache-read-only:[[:space:]]*\\$\\{\\{[[:space:]]*github\\.ref != 'refs/heads/dev' && github\\.ref != 'refs/heads/main'[[:space:]]*\\}\\}" 'backend-ci allows Gradle cache writes on dev and main'
require "$backend_ci" 'add-job-summary:[[:space:]]*always' 'backend-ci keeps Gradle job summary enabled'
require "$backend_ci" '--volume[[:space:]]+\$\{\{[[:space:]]*env\.GRADLE_USER_HOME[[:space:]]*\}\}:/data/cache/gradle' 'backend-ci Qodana mounts runner GRADLE_USER_HOME'
reject "$backend_ci" '^[[:space:]]*cache:[[:space:]]*gradle$' 'setup-java gradle cache is replaced by setup-gradle'
reject "$backend_ci" 'steps\.java\.outputs\.cache-hit' 'removed setup-java cache-hit output reference'

require "$static_analysis" 'uses:[[:space:]]*gradle/actions/setup-gradle@v6' 'static-analysis uses setup-gradle v6'
require "$static_analysis" 'add-job-summary:[[:space:]]*always' 'static-analysis keeps Gradle job summary enabled'
require "$static_analysis" '--volume[[:space:]]+\$\{\{[[:space:]]*env\.GRADLE_USER_HOME[[:space:]]*\}\}:/data/cache/gradle' 'static-analysis Qodana mounts runner GRADLE_USER_HOME'
reject "$static_analysis" '^[[:space:]]*cache:[[:space:]]*gradle$' 'static-analysis setup-java gradle cache is replaced by setup-gradle'

reject "$backend_ci" '^  deploy:' 'deployment job'
reject "$backend_ci" '(^|[[:space:]])aws([[:space:]]|$)|aws-actions|AWS_|OIDC|id-token: write|ECR|ECS|environment:' 'AWS access or deployment environment'

for worker_sync in "$repo_root"/.github/workflows/*worker-image-sync.yml; do
  if [[ -e "$worker_sync" ]]; then
    echo "forbidden branch policy: worker image sync workflow is enabled: $worker_sync" >&2
    exit 1
  fi
done

if [[ -e "$repo_root/scripts/verify-ecs-deployment.sh" || -e "$repo_root/scripts/test-verify-ecs-deployment.sh" ]]; then
  echo 'forbidden deployment-only ECS verification scripts remain' >&2
  exit 1
fi

echo 'Backend CI branch policy tests passed'
