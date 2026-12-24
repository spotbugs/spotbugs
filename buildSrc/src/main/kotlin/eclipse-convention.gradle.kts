plugins {
  id ("com.diffplug.eclipse.mavencentral")
}

eclipseMavenCentral {
  silenceEquoIDE()
  release("4.33.0") {
    compileOnly("org.eclipse.ant.core")
    compileOnly("org.eclipse.core.resources")
    compileOnly("org.eclipse.core.runtime")
    compileOnly("org.eclipse.jdt.core")
    compileOnly("org.eclipse.jdt.ui")
    compileOnly("org.eclipse.jface")
    compileOnly("org.eclipse.pde")
    compileOnly("org.eclipse.ui.workbench")
    testImplementation("org.eclipse.core.runtime")

    // TODO these packages are not listed in the manifest
    compileOnly("org.eclipse.pde.ui")
    compileOnly("org.eclipse.swt")

    // necessary to build with the org.eclipse.swt module
    useNativesForRunningPlatform()

    constrainTransitivesToThisRelease()
  }
}
