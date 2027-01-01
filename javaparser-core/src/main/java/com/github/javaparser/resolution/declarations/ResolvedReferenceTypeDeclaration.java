/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.resolution.declarations;

import com.github.javaparser.ast.AccessSpecifier;
import com.github.javaparser.resolution.MethodUsage;
import com.github.javaparser.resolution.UnsolvedSymbolException;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.resolution.types.ResolvedType;

import java.io.Serializable;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * @author Federico Tomassetti
 */
public interface ResolvedReferenceTypeDeclaration extends ResolvedTypeDeclaration, ResolvedTypeParametrizable {

    String JAVA_LANG_ENUM = java.lang.Enum.class.getCanonicalName();

    String JAVA_LANG_COMPARABLE = java.lang.Comparable.class.getCanonicalName();

    String JAVA_IO_SERIALIZABLE = Serializable.class.getCanonicalName();

    String JAVA_LANG_OBJECT = java.lang.Object.class.getCanonicalName();

    // Can't use java.lang.Record.class.getCanonicalName() since records were only added in Java 14.
    String JAVA_LANG_RECORD = "java.lang.Record";

    @Override
    default ResolvedReferenceTypeDeclaration asReferenceType() {
        return this;
    }

    @Override
    default boolean isReferenceType() {
        return true;
    }

    // /
    // / Ancestors
    // /
    /**
     * Resolves the types of all direct ancestors (i.e., the directly extended class and the directly implemented
     * interfaces) and returns the list of ancestors as a list of resolved reference types.
     * <p>
     * In case any ancestor cannot be resolved, an {@code UnsolvedSymbolException} is thrown. In order to obtain a list
     * of only the resolvable direct ancestors, use {@link #getAncestors(boolean)} and pass the value {@code true}.
     * <p>
     * Note that an ancestor can be parametrized types with values specified. For example:
     * <p>
     * class A implements Comparable&lt;String&gt; {}
     * <p>
     * In this case the ancestor is Comparable&lt;String&gt;
     *
     * @return The list of resolved ancestors.
     * @throws UnsolvedSymbolException if some ancestor could not be resolved.
     */
    default List<ResolvedReferenceType> getAncestors() {
        return getAncestors(false);
    }

    /**
     * Resolves the types of all direct ancestors (i.e., the directly extended class and the directly implemented
     * interfaces) and returns the list of ancestors as a list of resolved reference types.
     * <p>
     * If {@code acceptIncompleteList} is {@code false}, then an {@code UnsolvedSymbolException} is thrown if any
     * ancestor cannot be resolved. Otherwise, a list of only the resolvable direct ancestors is returned.
     *
     * @param acceptIncompleteList When set to {@code false}, this method throws an {@link UnsolvedSymbolException} if
     *                             one or more ancestor could not be resolved. When set to {@code true}, this method
     *                             does not throw an {@link UnsolvedSymbolException}, but the list of returned ancestors
     *                             may be incomplete in case one or more ancestor could not be resolved.
     * @return The list of resolved ancestors.
     * @throws UnsolvedSymbolException if some ancestor could not be resolved and {@code acceptIncompleteList} is set to
     *                                 {@code false}.
     */
    List<ResolvedReferenceType> getAncestors(boolean acceptIncompleteList);

    /**
     * The list of all the ancestors of the current declaration, direct and indirect.
     * This list does not contains duplicates with the exact same type parameters.
     * For example
     * if A inherits from B, and B inherits from C and implements D, and C inherits from E
     * By default the traversal is depth first
     */
    default List<ResolvedReferenceType> getAllAncestors() {
        return getAllAncestors(depthFirstFunc);
    }

    /**
     * The list of all the ancestors of the current declaration, direct and indirect.
     * This list does not contains duplicates with the exact same type parameters.
     * For example
     * if A inherits from B, and B inherits from C and implements D, and C inherits from E
     * Apply the specified traversal
     */
    default List<ResolvedReferenceType> getAllAncestors(
            Function<ResolvedReferenceTypeDeclaration, List<ResolvedReferenceType>> traverser) {
        return traverser.apply(this);
    }

    /*
     * depth first search all ancestors
     * In the example above, this method returns B,C,E,D
     */
    Function<ResolvedReferenceTypeDeclaration, List<ResolvedReferenceType>> depthFirstFunc = (rrtd) -> {
        List<ResolvedReferenceType> ancestors = new ArrayList<>();
        // We want to avoid infinite recursion in case of Object having Object as ancestor
        if (!rrtd.isJavaLangObject()) {
            for (ResolvedReferenceType ancestor : rrtd.getAncestors()) {
                ancestors.add(ancestor);
                for (ResolvedReferenceType inheritedAncestor : ancestor.getAllAncestors()) {
                    if (!ancestors.contains(inheritedAncestor)) {
                        ancestors.add(inheritedAncestor);
                    }
                }
            }
        }
        return ancestors;
    };

    /*
     * breadth first search all ancestors
     * In the example above, this method returns B,C,D,E
     */
    Function<ResolvedReferenceTypeDeclaration, List<ResolvedReferenceType>> breadthFirstFunc = (rrtd) -> {
        List<ResolvedReferenceType> ancestors = new ArrayList<>();
        // We want to avoid infinite recursion in case of Object having Object as ancestor
        if (!rrtd.isJavaLangObject()) {
            // init direct ancestors
            Deque<ResolvedReferenceType> queuedAncestors = new LinkedList<>(rrtd.getAncestors());
            ancestors.addAll(queuedAncestors);
            while (!queuedAncestors.isEmpty()) {
                ResolvedReferenceType queuedAncestor = queuedAncestors.removeFirst();
                queuedAncestor
                        .getTypeDeclaration()
                        .ifPresent(rtd -> new LinkedHashSet<>(queuedAncestor.getDirectAncestors())
                                .stream().forEach(ancestor -> {
                                    // add this ancestor to the queue (for a deferred search)
                                    queuedAncestors.add(ancestor);
                                    // add this ancestor to the list of ancestors
                                    if (!ancestors.contains(ancestor)) {
                                        ancestors.add(ancestor);
                                    }
                                }));
            }
        }
        return ancestors;
    };

    // /
    // / Fields
    // /
    /**
     * Note that the type of the field should be expressed using the type variables of this particular type.
     * Consider for example:
     * <p>
     * class Foo<E> { E field; }
     * <p>
     * class Bar extends Foo<String> { }
     * <p>
     * When calling getField("field") on Foo I should get a FieldDeclaration with type E, while calling it on
     * Bar I should get a FieldDeclaration with type String.
     * <p>
     * If several fields have this name, a field that is a member of this type has precedence over a field of a supertype
     * that is not inherited, for example a private one.
     */
    default ResolvedFieldDeclaration getField(String name) {
        if (hasVisibleField(name)) {
            return getVisibleField(name);
        }
        return getAllFields().stream()
                .filter(f -> f.getName().equals(name))
                .findFirst()
                .orElseThrow(() -> new UnsolvedSymbolException("Field not found: " + name));
    }

    /**
     * Consider only field or inherited field which is not private. If this type inherits a field of a class and a field
     * of an interface with this name, the result is the field of the interface. It is accessible everywhere, and a name
     * can denote a field only if no other field with this name is accessible (JLS 6.5.6.2).
     */
    default ResolvedFieldDeclaration getVisibleField(String name) {
        Optional<ResolvedFieldDeclaration> field = getVisibleFields(name).stream()
                .max(Comparator.comparing(f -> f.accessSpecifier() == AccessSpecifier.PUBLIC));
        if (field.isPresent()) {
            return field.get();
        }
        throw new IllegalArgumentException();
    }

    /**
     * Has this type a field with the given name?
     */
    default boolean hasField(String name) {
        return this.getAllFields().stream().anyMatch(f -> f.getName().equals(name));
    }

    /**
     * Either a declared field or inherited field which is not private.
     */
    default boolean hasVisibleField(String name) {
        return !getVisibleFields(name).isEmpty();
    }

    /**
     * Return a list of all fields, either declared in this declaration or inherited.
     */
    List<ResolvedFieldDeclaration> getAllFields();

    /**
     * Return a list of the fields that are members of this type: the declared fields and the inherited ones
     * (JLS 8.3). A field of a direct supertype is inherited if it is a member of that supertype, it is not private,
     * it is accessible from this type, and this type declares no field with the same name. A field without access
     * modifier is accessible only from types in the same package.
     */
    default List<ResolvedFieldDeclaration> getVisibleFields() {
        return getAllFields().stream()
                .map(ResolvedFieldDeclaration::getName)
                .distinct()
                .flatMap(name -> getVisibleFields(name).stream())
                .collect(Collectors.toList());
    }

    /**
     * Return a list of the fields of {@link #getVisibleFields()} with the given name: the declared field or, if this type
     * declares no field with this name, the inherited ones.
     */
    default List<ResolvedFieldDeclaration> getVisibleFields(String name) {
        List<ResolvedFieldDeclaration> fields = getDeclaredFields().stream()
                .filter(f -> f.getName().equals(name))
                .collect(Collectors.toList());
        if (fields.isEmpty()) {
            for (ResolvedReferenceType ancestor : getAncestors(true)) {
                ancestor.getTypeDeclaration().get().getVisibleFields(name).stream()
                        .filter(f -> inheritsFromSupertype(f.accessSpecifier(), f.declaringType()))
                        .map(ancestor::useThisTypeParametersOnTheGivenField)
                        .forEach(fields::add);
            }
        }
        return fields;
    }

    /**
     * Returns the member types with the given simple name: the declared one or, if this type declares none, the inherited
     * ones (JLS 8.5, 9.5).
     */
    default List<ResolvedReferenceTypeDeclaration> getMemberTypes(String name) {
        return hasInternalType(name) ? List.of(getInternalType(name)) : getInheritedMemberTypes(name);
    }

    /**
     * Returns the member types with the given simple name that this type inherits if it declares none. A type that is
     * inherited on several paths occurs several times.
     */
    default List<ResolvedReferenceTypeDeclaration> getInheritedMemberTypes(String name) {
        return getAncestors(true).stream()
                .flatMap(ancestor -> ancestor.getTypeDeclaration().get().getMemberTypes(name).stream())
                .filter(type -> inheritsFromSupertype(
                        ((HasAccessSpecifier) type).accessSpecifier(),
                        type.containerType().get()))
                .collect(Collectors.toList());
    }

    /**
     * Returns whether this type is static if it is a member type. Member interfaces, enums and records and the member
     * types of an interface are implicitly static (JLS 8.5.1, 8.9, 8.10, 9.5).
     */
    default boolean isStatic() {
        return !isClass();
    }

    /**
     * Returns whether this type inherits a member of a direct supertype. The arguments are the access of the member and
     * the type that declares it (JLS 8.2). A private member is not inherited. A member without access modifier is
     * inherited only in the package of the type that declares it. A member of an interface is implicitly public (JLS
     * 9.3, 9.4, 9.5).
     */
    private boolean inheritsFromSupertype(AccessSpecifier access, ResolvedTypeDeclaration declaringType) {
        return isPackageAccess(access, declaringType)
                ? declaringType.getPackageName().equals(getPackageName())
                : access != AccessSpecifier.PRIVATE;
    }

    private static boolean isPackageAccess(AccessSpecifier access, ResolvedTypeDeclaration declaringType) {
        return access == AccessSpecifier.NONE && !declaringType.isInterface() && !declaringType.isAnnotation();
    }

    /**
     * Returns whether a member of {@code declaringType} with the given access is inherited by this type, assuming
     * that this type is a subtype of {@code declaringType} (JLS 8.2). A member without access modifier is inherited
     * only if this type and all types between it and {@code declaringType} are in the package of {@code declaringType}.
     */
    default boolean isInheritedBy(AccessSpecifier access, ResolvedTypeDeclaration declaringType) {
        return inheritsFromSupertype(access, declaringType)
                && (!isPackageAccess(access, declaringType)
                        || getAncestors(true).stream()
                                .map(ResolvedReferenceType::getTypeDeclaration)
                                .filter(Optional::isPresent)
                                .map(Optional::get)
                                .anyMatch(d -> Objects.equals(d.getQualifiedName(), declaringType.getQualifiedName())
                                        || d.canBeAssignedTo(declaringType.asReferenceType())
                                                && d.isInheritedBy(access, declaringType)));
    }

    /**
     * Return a list of all the non static fields, either declared or inherited.
     */
    default List<ResolvedFieldDeclaration> getAllNonStaticFields() {
        return getAllFields().stream().filter(it -> !it.isStatic()).collect(Collectors.toList());
    }

    /**
     * Return a list of all the static fields, either declared or inherited.
     */
    default List<ResolvedFieldDeclaration> getAllStaticFields() {
        return getAllFields().stream().filter(it -> it.isStatic()).collect(Collectors.toList());
    }

    /**
     * Return a list of all the fields declared in this type.
     */
    default List<ResolvedFieldDeclaration> getDeclaredFields() {
        return getAllFields().stream()
                .filter(it -> it.declaringType().getQualifiedName().equals(getQualifiedName()))
                .collect(Collectors.toList());
    }

    // /
    // / Methods
    // /
    /**
     * Return a list of all the methods declared in this type declaration.
     */
    Set<ResolvedMethodDeclaration> getDeclaredMethods();

    /**
     * Return a list of all the methods declared of this type declaration, either declared or inherited.
     * Note that it should not include overridden methods.
     */
    Set<MethodUsage> getAllMethods();

    // /
    // / Assignability
    // /
    /**
     * Can we assign instances of the given type to variables having the type defined
     * by this declaration?
     */
    boolean isAssignableBy(ResolvedType type);

    /**
     * Can we assign instances of the type defined by this declaration to variables having the type defined
     * by the given type?
     */
    default boolean canBeAssignedTo(ResolvedReferenceTypeDeclaration other) {
        return other.isAssignableBy(this);
    }

    /**
     * Can we assign instances of the given type to variables having the type defined
     * by this declaration?
     */
    boolean isAssignableBy(ResolvedReferenceTypeDeclaration other);

    // /
    // / Annotations
    // /
    /**
     * Has the type at least one annotation declared having the specified qualified name?
     */
    boolean hasDirectlyAnnotation(String qualifiedName);

    /**
     * Has the type at least one annotation declared or inherited having the specified qualified name?
     * By default, the subclasses do not inherit the annotation declared on the parent class.
     * However, there is a way to propagate particular annotations throughout the class hierarchy using the @Inherited annotation.
     */
    default boolean hasAnnotation(String qualifiedName) {
        if (hasDirectlyAnnotation(qualifiedName)) {
            return true;
        }
        return isClass()
                && getAllAncestors().stream()
                        .filter(it -> it.asReferenceType().getTypeDeclaration().isPresent())
                        .filter(it ->
                                it.asReferenceType().getTypeDeclaration().get().isClass())
                        .map(it -> it.asReferenceType().getTypeDeclaration().get())
                        .anyMatch(rrtd ->
                                rrtd.hasDirectlyAnnotation(qualifiedName) && rrtd.isInheritedAnnotation(qualifiedName));
    }

    /**
     * Returns true if the specified annotation is inheritable.
     */
    default boolean isInheritedAnnotation(String name) {
        Optional<ResolvedAnnotationDeclaration> declaration = getDeclaredAnnotation(name);
        return declaration.isPresent() && declaration.get().isInheritable();
    }

    /**
     * Returns the resolved annotation corresponding to the specified name and declared in this type declaration.
     */
    default Optional<ResolvedAnnotationDeclaration> getDeclaredAnnotation(String name) {
        return getDeclaredAnnotations().stream()
                .filter(annotation -> annotation.getQualifiedName().endsWith(name))
                .findFirst();
    }

    /**
     * Return a collection of all annotations declared in this type declaration.
     */
    default Set<ResolvedAnnotationDeclaration> getDeclaredAnnotations() {
        throw new UnsupportedOperationException(
                "Getting declared annotation is not supproted on this type " + this.getName());
    }

    /**
     * This means that the type has a functional method. Conceptually, a functional interface has exactly one abstract method.
     * Typically these classes has the FunctionInterface annotation but this is not mandatory.
     */
    boolean isFunctionalInterface();

    // /
    // / Type parameters
    // /
    @Override
    default Optional<ResolvedTypeParameterDeclaration> findTypeParameter(String name) {
        for (ResolvedTypeParameterDeclaration tp : this.getTypeParameters()) {
            if (tp.getName().equals(name)) {
                return Optional.of(tp);
            }
        }
        if (this.containerType().isPresent()) {
            return this.containerType().get().findTypeParameter(name);
        }
        return Optional.empty();
    }

    List<ResolvedConstructorDeclaration> getConstructors();

    /**
     * We don't make this _ex_plicit in the data representation because that would affect codegen
     * and make everything generate like {@code <T extends Object>} instead of {@code <T>}
     *
     * @return true, if this represents {@code java.lang.Object}
     * @see ResolvedReferenceType#isJavaLangObject()
     * @see <a href="https://github.com/javaparser/javaparser/issues/2044">https://github.com/javaparser/javaparser/issues/2044</a>
     */
    default boolean isJavaLangObject() {
        return // Consider anonymous classes
        this.isClass() && !isAnonymousClass() && hasName() && JAVA_LANG_OBJECT.equals(getQualifiedName());
    }

    /**
     * @return true, if this represents {@code java.lang.Enum}
     * @see ResolvedReferenceType#isJavaLangEnum()
     */
    default boolean isJavaLangEnum() {
        return this.isEnum() && JAVA_LANG_ENUM.equals(getQualifiedName());
    }

    /**
     * @return true if this represents {@code java.lang.Record}
     * @see ResolvedReferenceType#isJavaLangRecord()
     */
    default boolean isJavaLangRecord() {
        return this.isRecord() && JAVA_LANG_RECORD.equals(getQualifiedName());
    }
}
