---
name: False negative report
about: Report a SpotBugs bug pattern that is missing for code that should be flagged
title: ''
labels: 'false negative'
assignees: ''
---

**Before opening a false-negative report**

* Search existing issues and pull requests for the same detector or bug pattern.
* Check the project discussions for an existing report.
* Confirm that this issue belongs to SpotBugs rather than an IDE or plugin integration.

**Expected detector and warning**

- Bug type / warning text:
- Detector class, if known:

**Minimal reproducer**

Provide a small, complete Java class or project and the command used to run SpotBugs.

```java
public class FalseNegativeReproducer {
    // Replace this with code that should produce a warning.
}
```

**Expected behavior**

Explain which bug should be reported and why.

**Environment**

- Java version:
- SpotBugs version:
- Interface used (CLI, Gradle, Maven, Ant, IDE, etc.):
- Relevant plugin versions:

**Additional context**

Add logs, filter configuration, or other details that may help reproduce the report.
