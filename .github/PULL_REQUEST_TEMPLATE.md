## Summary

<!-- Describe what this PR changes and why. -->

## Type of Change
- [ ] Bug fix
- [ ] New feature
- [ ] Performance / battery improvement
- [ ] Documentation / CI

## Verification Checklist
- [ ] `./gradlew :app:testDebugUnitTest` passes locally
- [ ] `./gradlew :app:lintVitalRelease` passes with no errors
- [ ] Zero broad storage permissions (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_*`) added
- [ ] No secrets or OAuth tokens hardcoded or logged
- [ ] Adaptive layout & edge-to-edge insets verified
