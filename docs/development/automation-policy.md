# Automation policy

## Objective

Enable high-throughput AI-first development **without routine human PR merges**. The rules should be enforceable by GitHub Actions, repo rulesets and/or a dedicated GitHub App; a Markdown label alone must never grant merge authority.

## Task lifecycle

`Backlog → Ready → Claimed → In Progress → In Review → Done`; `Blocked` and `Needs Human` are side states. A task can be claimed only if Ready, unblocked and not actively leased. Use atomic claim operations or a single coordinator; leases have heartbeat/TTL and recover cleanly on abandoned runs. Agent identity, human sponsor, lease ID, branch and linked PR are auditable. Do not permit two simultaneous leases for a task. Do not auto-start arbitrary workloads just because an untrusted GitHub issue is opened.

## Auto-merge tiers

| Tier | Examples | Policy |
|---|---|---|
| A: routine | features, fixes, tests, docs, workflows, tooling | Reviewed and approved by `AI review`; auto-merged once required CI checks pass |
| B: coordinated | `src/platform/`, `src/net/`, `docs/architecture.md`, build files | Reviewed and approved by `AI review`; auto-merged once required CI and parity/integration checks pass |
| C: held | PRs with an explicit hold label (`hold`, `needs-human`, `do-not-merge`, `status:blocked`, `tier:c`) | Auto-merge paused until the maintainer removes the hold label |

**Critical safeguard:** never put privileged auto-merge credentials or API secrets in an untrusted fork PR runner. External fork PRs do not receive `AI review` secrets or auto-merge.

## Required conditions for unattended merge

1. PR originates from a same-repo branch (not an external fork) and is not a draft; the auto-merge job skips drafts cleanly instead of failing the workflow.
2. Merge base has no conflicts.
3. The PR is up to date with `main` and the required checks (`Bootstrap checks`, `PR policy gate`, `AI review`) pass.
4. `AI review` approves the exact head commit with no unresolved critical/major bugs, security/secret leaks, license violations, or determinism/networking regressions.
5. No explicit hold label (`hold`, `needs-human`, `do-not-merge`, `status:blocked`, `tier:c`) is present on the PR.
6. Auto-merge uses GitHub's normal merge path (`--squash --match-head-commit`) and never force-pushes `main`.

## Repo/GitHub setup guidance

- Protect `main`: PR-only, forbid force pushes and deletions, required status checks; **do not require human CODEOWNER or manual maintainer reviews** for same-repo PRs.
- Enable native GitHub auto-merge so `PR Automation` can queue squash merges automatically once `AI review` approves.
- Keep GitHub Actions `GITHUB_TOKEN` read-only by default; elevate individual trusted jobs only where essential. Never run fork PR code with secrets or write permissions.
- CI status checks must be named consistently and cannot be silently skipped.
- Site deployment runs after `main` updates, separately from PR tests, and publishes the verified deployed commit SHA.

## Review/incident handling

If CI fails or `AI review` flags critical/major findings, return the task to the coding agent with logs so it can push a fix. Revert regressions via a new PR; preserve audit logs and never silently delete evidence.

## Sources

- GitHub auto-merge: https://docs.github.com/en/pull-requests/how-tos/merge-and-close-pull-requests/automatically-merging-a-pull-request
- GitHub Actions security: https://docs.github.com/en/actions/reference/security/secure-use
- GitHub Pages deployment: https://docs.github.com/en/pages/getting-started-with-github-pages/using-custom-workflows-with-github-pages

## Current operating mode

- **Maintainers:** `@admiraly` (admin), `@Hxgg22` and `@Satixfied` (maintain).
- **Automated PR review and merge:** `.github/workflows/ai-pr-review.yml` runs `PR policy gate`, `AI review` (using `OPENCODE_GO_API_KEY` / `OPENCODE_API_KEY` with `deepseek-v4.1-flash` by default, or `OPENAI_API_KEY` / `ANTHROPIC_API_KEY` / `GEMINI_API_KEY` from repository secrets), and native GitHub auto-merge for all eligible same-repo pull requests.
- **No CODEOWNERS human gate:** `.github/CODEOWNERS` is removed. Same-repo PRs do not wait on human approval; only drafts, external fork PRs, `AI review` critical/major rejections, or explicit hold labels (`hold`, `needs-human`, `do-not-merge`, `status:blocked`, `tier:c`) prevent auto-merge.
- **Full 3DS build check:** `.github/workflows/full-build.yml` builds the default app in the pinned devkitARM image on every push to `main` and on PRs that change its inputs.
- **External fork PRs:** Fork PRs do not receive repository secrets or auto-merge and require a maintainer review before merge.
- **Self-hosted Linux CI runners (`wings02`):** Same-repo PRs, `main` pushes, and `workflow_dispatch` runs route Linux jobs across 7 persistent self-hosted runners (`[self-hosted, linux, x64, min3dstry]`) on `wings02` using an asymmetric NUMA split (4 runners pinned to Node 0 with 4 memory channels and local PCIe SSD/NIC affinity; 3 runners pinned to Node 1 with 3 memory channels). Each runner maintains an isolated `GRADLE_USER_HOME` and passes `M3DS_DOCKER_CPUSET_CPUS`/`M3DS_DOCKER_CPUSET_MEMS` into pinned `devkitpro/devkitarm` Docker builds. External fork PRs automatically fall back to GitHub-hosted `ubuntu-latest` and never execute on persistent self-hosted runners or access secrets; `Windows host tests` remains on `windows-latest` and `Pages` stays on `ubuntu-latest`. ARM11 smoke jobs are scoped as described below. While the `wings02` runners are offline, `full-build.yml` and `upstream-arm11-smoke.yml` temporarily run their Linux jobs on `ubuntu-latest` so `main` pushes and same-repo PRs are not queued indefinitely; restore the self-hosted `runs-on` expressions when the runners return.
- **Superseded runs:** `full-build.yml` and `upstream-arm11-smoke.yml` cancel an in-progress run for the same pull request or branch when a newer one starts, so a stale commit cannot hold the queue. Manual `workflow_dispatch` runs use a per-run group and are never canceled by a push.
- **Main failure alerts:** `main-failure-alert.yml` opens or comments on a `[main] <workflow> failed` issue when `Upstream ARM11 smoke` or `3DS full build` fails on a `main` push or dispatch, with the run URL and commit. Pull-request runs and fork repositories are ignored.
- **Live building registry gate:** the unified smoke runs `runBuildingLayersJvm` against the staged Glacier map and atlas and fails if the stock draw set loses any POWER (26), DISTRIBUTION (28), LIQUID (21) or MATERIAL (52) building. The offline CTM starts at 40s, after the hosted `UPSTREAM_SP_READY` window (~32s).
- **Azahar full-build retry:** `verify_azahar.py` retries a model once only when both FPS counters are zero (`Non-positive FPS`), the observed Azahar startup race. Other telemetry, parity, audio or screenshot failures fail immediately.
- **TeaVM C compilation:** the full app’s loader, standalone ARM11 probes, and generated-C host probes compile TeaVM classes in size-balanced batches with up to four compiler workers by default. The runtime and native platform glue stay in one translation unit. The unified ROM, single-player ROM, and campaign-background ARM11 probe default to one translation unit because a split unified ROM exhausted the stack during the Ground Zero save replay. Each probe keeps its existing compiler, optimization flags, and verification. The build logs print the TeaVM compile time. Set `M3DS_TEAVM_JOBS=1` at the compiler invocation (inside the container for ARM11) to compare with the original single translation unit.
- **Unified ARM11 branch range:** the single translation unit is compiled with function sections so the linker can resolve long branches between functions. This keeps the stock save-writing compiler layout and optimization level.
- **Hosted unified ARM11 build memory:** the unified smoke build adds 4 GiB of swap on the ephemeral GitHub-hosted runner to give the serial TeaVM C compile more room when GCC peaks. The ROM uses the same compiler and optimization flags.
