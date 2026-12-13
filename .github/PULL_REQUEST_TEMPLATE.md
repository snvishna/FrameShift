## Summary

<!-- Describe what this PR changes and why. -->

## Type of Change
- [ ] Bug fix
- [ ] New feature
- [ ] Performance / battery improvement
- [ ] Documentation / CI

## Verification Checklist
- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` passes locally
- [ ] CHANGELOG.md updated for user-visible changes
- [ ] Zero broad storage permissions (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_*`) added
- [ ] No secrets or OAuth tokens hardcoded or logged
- [ ] Adaptive layout & edge-to-edge insets verified
