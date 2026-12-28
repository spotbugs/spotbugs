---
name: False positive report
about: Report a SpotBugs warning that appears to be incorrect
title: ''
labels: 'false positive'
assignees: ''
---

**Before opening a false-positive report**

* Search existing issues and pull requests for the same detector or warning.
* Check the project discussions for an existing report.
* Confirm that this issue belongs to SpotBugs rather than an IDE or plugin integration.

**Detector and warning**

- Bug type / warning text:
- Detector class, if known:

**Minimal reproducer**

Provide a small, complete Java class or project and the command used to run SpotBugs.

```java
public class FalsePositiveReproducer {
    // Replace this with code that triggers the incorrect warning.
}
```

**Expected behavior**

Explain why the warning is incorrect.

**Environment**

- Java version:
- SpotBugs version:
- Interface used (CLI, Gradle, Maven, Ant, IDE, etc.):
- Relevant plugin versions:

**Additional context**

Add logs, suppression configuration, or other details that may help reproduce the report.
