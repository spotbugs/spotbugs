/*
 * Contributions to FindBugs
 * Copyright (C) 2008, Andrei Loskutov
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */
package de.tobject.findbugs.builder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.jdt.core.IClasspathContainer;
import org.eclipse.jdt.core.IClasspathEntry;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.internal.launching.JREContainer;
import org.eclipse.jdt.launching.JavaRuntime;
import org.eclipse.osgi.service.resolver.BundleDescription;
import org.eclipse.osgi.service.resolver.ExportPackageDescription;
import org.eclipse.pde.core.plugin.IPluginLibrary;
import org.eclipse.pde.core.plugin.IPluginModelBase;
import org.eclipse.pde.core.plugin.PluginRegistry;
import org.eclipse.pde.core.plugin.TargetPlatform;
import org.osgi.resource.Resource;

import de.tobject.findbugs.FindbugsPlugin;

/**
 * Helper class to resolve full classpath for Eclipse plugin projects. Plugin
 * projects are very special for Eclipse and they differ from "usual" java
 * projects...
 *
 * @author Andrei
 */
public class PDEClassPathGenerator {

    private static final Set<String> JRE_LIBRARY_NAMES =
            Set.of("rt.jar", "jrt-fs.jar", "jce.jar");

    /**
     * @param javaProject non null
     * @return never null (may be empty array)
     */
    public static String[] computeClassPath(IJavaProject javaProject) {
        Collection<String> classPath = Collections.emptySet();
        try {
            // first try to check and resolve plugin project. It can fail if
            // there is no
            // PDE plugins installed in the current Eclipse instance (PDE is
            // optional)
            classPath = createPluginClassPath(javaProject);
        } catch (NoClassDefFoundError ce) {
            // ok, we do not have PDE installed, now try to get default java
            // classpath
            classPath = createJavaClasspath(javaProject);
        }
        return classPath.toArray(new String[classPath.size()]);
    }

    @SuppressWarnings("restriction")
    private static Set<String> createJavaClasspath(IJavaProject javaProject) {
        LinkedHashSet<String> classPath = new LinkedHashSet<>();
        try {
            // doesn't return jre libraries
            String[] defaultClassPath = JavaRuntime.computeDefaultRuntimeClassPath(javaProject);
            for (String classpathEntry : defaultClassPath) {
                IPath path = new Path(classpathEntry);
                if (isValidPath(path)) {
                    classPath.add(path.toOSString());
                }
            }

            // add CPE_CONTAINER classpathes
            IClasspathEntry[] rawClasspath = javaProject.getRawClasspath();
            for (IClasspathEntry entry : rawClasspath) {
                if (entry.getEntryKind() == IClasspathEntry.CPE_CONTAINER) {
                    IClasspathContainer classpathContainer =
                            JavaCore.getClasspathContainer(entry.getPath(), javaProject);
                    if (classpathContainer instanceof JREContainer) {
                        IClasspathEntry[] classpathEntries = classpathContainer.getClasspathEntries();
                        for (IClasspathEntry iClasspathEntry : classpathEntries) {
                            IPath path = iClasspathEntry.getPath();
                            // smallest possible fix for #1228 Eclipse plugin always uses host VM to resolve JDK classes
                            if (isValidPath(path)
                                    && JRE_LIBRARY_NAMES.contains(path.lastSegment())) {
                                classPath.add(path.toOSString());
                            }
                        }
                    }
                }
            }
        } catch (CoreException e) {
            FindbugsPlugin.getDefault().logException(e, "Could not compute aux. classpath for project " + javaProject);
        }
        return classPath;
    }

    /**
     * @param path may be null
     * @return true if the path is considered as valid for the classpath
     */
    private static boolean isValidPath(IPath path) {
        // segmentCount() > 1 is workaround for https://bugs.eclipse.org/bugs/show_bug.cgi?id=281189
        // classpath contains unlikely one of root directories like /lib/ "as is"
        return path != null && path.segmentCount() > 1 && path.toFile().exists();
    }

    private static Collection<String> createPluginClassPath(IJavaProject javaProject) {
        Set<String> javaClassPath = createJavaClasspath(javaProject);
        IPluginModelBase model = PluginRegistry.findModel(javaProject.getProject());
        if (model == null || model.getPluginBase().getId() == null) {
            return javaClassPath;
        }

        BundleDescription target = model.getBundleDescription();
        // target is null if plugin uses non OSGI format
        if (target == null) {
            return javaClassPath;
        }

        List<String> pdeClassPath = new ArrayList<>(javaClassPath);
        // LinkedHashSet keeps the classpath order stable between runs
        Set<BundleDescription> bundles = new LinkedHashSet<>();
        addDependentBundles(target, bundles);
        // the analyzed bundle itself may be reached again through dependency cycles
        bundles.remove(target);

        for (BundleDescription bd : bundles) {
            appendBundleToClasspath(bd, pdeClassPath);
        }
        return pdeClassPath;
    }

    private static void appendBundleToClasspath(BundleDescription bd, List<String> pdeClassPath) {
        // The cast is required: it binds to findModel(Resource) (PDE 3.18+) and not to the
        // findModel(BundleDescription) overload which has been removed from newer PDE versions.
        IPluginModelBase model = PluginRegistry.findModel((Resource) bd);
        if (model == null) {
            return;
        }

        IResource resource = model.getUnderlyingResource();
        if (resource != null) {
            // Workspace plug-in: its install location is the project root, which is NOT a part
            // of the classpath, so add output folders and the libraries inside the project instead
            appendWorkspaceBundleToClasspath(resource.getProject(), model, pdeClassPath);
            return;
        }

        String installLocation = model.getInstallLocation();
        if (installLocation == null) {
            return;
        }

        IPath installPath = new Path(installLocation);

        // jar-shaped bundle
        if (installPath.toFile().isFile()) {
            addToClasspath(installPath, pdeClassPath);
            return;
        }

        // directory-shaped bundle: add all Bundle-ClassPath entries.
        // Note: the type of libraries declared via Bundle-ClassPath is null, so only skip resources
        for (IPluginLibrary library : model.getPluginBase().getLibraries()) {
            if (IPluginLibrary.RESOURCE.equals(library.getType())) {
                continue;
            }

            String libraryName = expandLibraryName(library.getName());
            if (libraryName.isEmpty()) {
                continue;
            }

            addToClasspath(resolveLibrary(model, libraryName), pdeClassPath);
        }
    }

    /**
     * Adds classes of a plug-in located in the workspace. Usually these are already on the classpath
     * computed by {@link JavaRuntime#computeDefaultRuntimeClassPath(IJavaProject)}, which resolves
     * project entries of "Plug-in Dependencies" containers to their output folders, but not if the
     * bundle is only reachable via the OSGi wiring (e.g. fragments) or if JDT is configured to only
     * include exported entries of required projects.
     */
    private static void appendWorkspaceBundleToClasspath(IProject project, IPluginModelBase model,
            List<String> pdeClassPath) {
        boolean hasOutputFolders = false;
        IJavaProject javaProject = JavaCore.create(project);
        if (javaProject != null && javaProject.exists()) {
            try {
                IPath defaultOutputLocation = ResourceUtils.relativeToAbsolute(javaProject.getOutputLocation());
                for (IClasspathEntry entry : javaProject.getRawClasspath()) {
                    if (entry.getEntryKind() == IClasspathEntry.CPE_SOURCE && !entry.isTest()) {
                        addToClasspath(ResourceUtils.getOutputLocation(entry, defaultOutputLocation), pdeClassPath);
                        hasOutputFolders = true;
                    }
                }
            } catch (JavaModelException e) {
                FindbugsPlugin.getDefault().logException(e, "Could not compute output folders for project " + project);
            }
        }

        // Bundle-ClassPath entries inside the project. "." is covered by the output folders above,
        // but binary plug-in projects (without Java nature or without source folders) contain their
        // prebuilt classes directly in the project root, so "." must be kept for them
        for (IPluginLibrary library : model.getPluginBase().getLibraries()) {
            if (IPluginLibrary.RESOURCE.equals(library.getType())) {
                continue;
            }

            String libraryName = expandLibraryName(library.getName());
            if (libraryName.isEmpty() || (".".equals(libraryName) && hasOutputFolders)) {
                continue;
            }

            addToClasspath(resolveLibrary(model, libraryName), pdeClassPath);
        }
    }

    /**
     * Resolves a (already expanded) Bundle-ClassPath entry of the given plug-in. If the library is
     * not present in the plug-in itself, it may be supplied by one of its attached fragments, e.g.
     * a host declaring {@code $os$/platform.jar} which is only shipped in a platform specific
     * fragment. This mirrors the PDE behavior of {@code ClasspathUtilCore.addLibraries()}.
     *
     * @return the absolute location of the library, or null if it could not be found
     */
    private static IPath resolveLibrary(IPluginModelBase model, String libraryName) {
        IPath location = getLibraryLocation(model, libraryName);
        if (location != null || ".".equals(libraryName) || model.isFragmentModel()) {
            return location;
        }
        return findLibraryInFragments(model, libraryName);
    }

    private static IPath findLibraryInFragments(IPluginModelBase hostModel, String libraryName) {
        BundleDescription host = hostModel.getBundleDescription();
        if (host == null) {
            return null;
        }

        for (BundleDescription fragment : host.getFragments()) {
            if (!fragment.isResolved()) {
                continue;
            }

            IPluginModelBase fragmentModel = PluginRegistry.findModel((Resource) fragment);
            if (fragmentModel == null || !fragmentModel.isEnabled()) {
                continue;
            }

            IPath location = getLibraryLocation(fragmentModel, libraryName);
            if (location != null) {
                return location;
            }
        }
        return null;
    }

    /**
     * @return the absolute location of the library inside the given plug-in, or null if the
     *         library does not exist there
     */
    private static IPath getLibraryLocation(IPluginModelBase model, String libraryName) {
        IResource resource = model.getUnderlyingResource();
        if (resource != null) {
            IProject project = resource.getProject();
            if (".".equals(libraryName)) {
                return project.getLocation();
            }
            IResource member = project.findMember(libraryName);
            return member != null ? member.getLocation() : null;
        }

        String installLocation = model.getInstallLocation();
        if (installLocation == null) {
            return null;
        }

        IPath libraryPath = new Path(libraryName);
        IPath location = libraryPath.isAbsolute()
                ? libraryPath
                : new Path(installLocation).append(libraryPath);
        return location.toFile().exists() ? location : null;
    }

    private static void addToClasspath(IPath location, List<String> pdeClassPath) {
        if (!isValidPath(location)) {
            return;
        }

        String locationStr = location.toOSString();
        if (!pdeClassPath.contains(locationStr)) {
            pdeClassPath.add(locationStr);
        }
    }

    private static void addDependentBundles(BundleDescription bd, Set<BundleDescription> bundles) {
        // Resolved fragments are added together with their host, so platform specific
        // fragments (e.g. SWT) contribute their classes. Only fragments resolved in the
        // PDE target state (i.e. matching target os/ws/arch) are considered.

        addDependentBundles(bd.getResolvedRequires(), bundles);
        addImportedBundles(bd, bundles);

        for (BundleDescription fragment : bd.getFragments()) {
            if (!fragment.isResolved()) {
                continue;
            }

            if (!bundles.add(fragment)) {
                continue;
            }

            addDependentBundles(fragment.getResolvedRequires(), bundles);
            addImportedBundles(fragment, bundles);
        }
    }

    private static void addDependentBundles(BundleDescription[] dependencies, Set<BundleDescription> bundles) {
        for (BundleDescription dependency : dependencies) {
            if (dependency == null) {
                continue;
            }

            if (!bundles.add(dependency)) {
                continue;
            }

            addDependentBundles(dependency, bundles);
        }
    }

    private static void addImportedBundles(BundleDescription bd, Set<BundleDescription> bundles) {
        for (ExportPackageDescription imported : bd.getResolvedImports()) {
            BundleDescription exporter = imported.getExporter();
            if (exporter == null
                    || (Objects.equals(bd.getSymbolicName(), exporter.getSymbolicName())
                            && Objects.equals(bd.getVersion(), exporter.getVersion()))) {
                continue;
            }

            if (!bundles.add(exporter)) {
                continue;
            }

            addDependentBundles(exporter, bundles);
        }
    }

    private static String expandLibraryName(String libraryName) {
        if (libraryName == null || libraryName.isEmpty()) {
            return "";
        }

        return libraryName
                .replace("$ws$", "ws" + IPath.SEPARATOR + TargetPlatform.getWS())
                .replace("$os$", "os" + IPath.SEPARATOR + TargetPlatform.getOS())
                .replace("$nl$", "nl" + IPath.SEPARATOR + TargetPlatform.getNL())
                .replace("$arch$", "arch" + IPath.SEPARATOR + TargetPlatform.getOSArch());
    }
}
