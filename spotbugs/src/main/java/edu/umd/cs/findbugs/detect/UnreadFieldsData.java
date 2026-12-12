/*
 * FindBugs - Find Bugs in Java programs
 * Copyright (C) 2003-2008 University of Maryland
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

package edu.umd.cs.findbugs.detect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import edu.umd.cs.findbugs.ProgramPoint;
import edu.umd.cs.findbugs.SourceLineAnnotation;
import edu.umd.cs.findbugs.ba.XField;
import edu.umd.cs.findbugs.classfile.ClassDescriptor;
import edu.umd.cs.findbugs.util.MultiMap;

/**
 * @author  pugh
 */
public class UnreadFieldsData {
    final Map<XField, Set<ProgramPoint>> assumedNonNull = new HashMap<>();

    /**
     * Places in lambda bodies where a field is assumed non-null, but the field is definitely written before the lambda
     * is created. They are moved to {@link #assumedNonNull} in {@code report()} unless the field is stable.
     */
    final Map<XField, Set<ProgramPoint>> lambdaReadsPendingStability = new HashMap<>();

    /** Instance fields with at least one write of a value that is possibly null. */
    final Set<XField> possiblyNullWrittenFields = new HashSet<>();

    final Map<XField, ProgramPoint> threadLocalAssignedInConstructor = new HashMap<>();

    final Set<XField> nullTested = new HashSet<>();

    final Set<XField> containerFields = new TreeSet<>();

    final MultiMap<XField, String> unknownAnnotation = new MultiMap<>(LinkedList.class);

    final Set<String> abstractClasses = new HashSet<>();

    final Set<String> hasNonAbstractSubClass = new HashSet<>();

    final Set<String> classesScanned = new HashSet<>();

    /**
     * Dotted names of the nestmates of each scanned class that has a nest (Java 11+), including the class itself. A
     * nestmate can write a private field directly, without a synthetic accessor.
     */
    final Map<String, Set<String>> nestMates = new HashMap<>();

    /** Scanned classes whose nestmates could not be determined, e.g. because the nest host is missing. */
    final Set<String> classesWithUnknownNestMates = new HashSet<>();

    /**
     * Fields, as {@code dotted.ClassName.fieldName}, for which an accessor able to write them (VarHandle, setter
     * MethodHandle, field updater, reflected {@code Field}) is created, wherever that accessor is stored.
     */
    final Set<String> reflectivelyWritableFields = new HashSet<>();

    /** Dotted names of classes for which such an accessor is created with a field name that is not a constant. */
    final Set<String> classesWithReflectivelyWritableFields = new HashSet<>();

    /**
     * Field names for which such an accessor is created with a class that is not a constant (e.g. {@code getClass()}): a
     * field with this name in any class may be written.
     */
    final Set<String> reflectivelyWritableFieldNames = new HashSet<>();

    /** Set when such an accessor is created with neither a constant class nor a constant field name: any field may be written. */
    boolean anyFieldReflectivelyWritable;

    final Set<XField> fieldsOfNativeClasses = new HashSet<>();

    final Set<XField> reflectiveFields = new HashSet<>();

    final Set<XField> fieldsOfSerializableOrNativeClassed = new HashSet<>();

    final Set<XField> staticFieldsReadInThisMethod = new HashSet<>();

    final Set<XField> allMyFields = new TreeSet<>();

    final Set<XField> myFields = new TreeSet<>();

    final Set<XField> writtenFields = new HashSet<>();


    final Map<XField, SourceLineAnnotation> fieldAccess = new HashMap<>();

    final Set<XField> writtenNonNullFields = new HashSet<>();

    final Set<String> calledFromConstructors = new HashSet<>();

    final Set<XField> writtenInConstructorFields = new HashSet<>();

    final Set<XField> writtenInInitializationFields = new HashSet<>();

    final Set<XField> writtenOutsideOfInitializationFields = new HashSet<>();

    final Set<XField> readFields = new HashSet<>();

    final Set<XField> constantFields = new HashSet<>();

    final Set<String> needsOuterObjectInConstructor = new HashSet<>();

    final Set<String> innerClassCannotBeStatic = new HashSet<>();

    final HashSet<ClassDescriptor> toldStrongEvidenceForIntendedSerialization = new HashSet<>();

    public boolean isContainerField(XField f) {
        return containerFields.contains(f);
    }

    public void strongEvidenceForIntendedSerialization(ClassDescriptor c) {
        toldStrongEvidenceForIntendedSerialization.add(c);
    }

    public boolean existsStrongEvidenceForIntendedSerialization(ClassDescriptor c) {
        return toldStrongEvidenceForIntendedSerialization.contains(c);
    }

    public boolean isWrittenOutsideOfInitialization(XField f) {
        return writtenOutsideOfInitializationFields.contains(f);
    }

    public boolean isReflexive(XField f) {
        return reflectiveFields.contains(f);
    }

    public Set<? extends XField> getReadFields() {
        return readFields;
    }

    public Set<? extends XField> getWrittenFields() {
        return writtenFields;
    }

    public boolean isWrittenInConstructor(XField f) {
        return writtenInConstructorFields.contains(f);
    }

    public boolean isWrittenDuringInitialization(XField f) {
        return writtenInInitializationFields.contains(f);
    }

}
