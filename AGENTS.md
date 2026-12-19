# Workflow

- Start every change from the latest `main`: `git fetch`, then branch off
  `origin/main`. Don't stack branches or reuse merged ones.
- Never push to `main`. Open a PR, wait for CI, and squash merge it once the user
  says to.
- To release, change `mod_version` in `gradle.properties` in a PR. Merging it makes
  CI tag and release `v<mod_version>`. Merging without changing it releases
  nothing. Never create tags or releases by hand.
- This repo is public. Keep personal details and server details out of it,
  including commits and PRs.

See [README.md](README.md) for how to build, test and add a feature.
