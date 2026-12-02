package com.mikkytrionze.churchmanagement.search.domain.model;

/**
 * Registry of searchable record types. Every physical index and alias name is derived from the
 * runtime {@code search.index.prefix}, so no environment prefix is hardcoded.
 */
public enum SearchEntityType {
    CHURCH("churches", "CHURCH:VIEW", "search.groups.churches", "churchSearchDocumentHydrator"),
    MEMBER("members", "MEMBERS:VIEW", "search.groups.people", "memberSearchDocumentHydrator");

    private final String aliasSuffix;
    private final String requiredPermission;
    private final String labelKey;
    private final String hydratorBeanName;

    SearchEntityType(String aliasSuffix, String requiredPermission, String labelKey, String hydratorBeanName) {
        this.aliasSuffix = aliasSuffix;
        this.requiredPermission = requiredPermission;
        this.labelKey = labelKey;
        this.hydratorBeanName = hydratorBeanName;
    }

    public String aliasSuffix() {
        return aliasSuffix;
    }

    public String requiredPermission() {
        return requiredPermission;
    }

    public String labelKey() {
        return labelKey;
    }

    /** Spring bean name of the MySQL hydrator that renders display data for this type. */
    public String hydratorBeanName() {
        return hydratorBeanName;
    }

    public String readAlias(String prefix) {
        return prefix + "-" + aliasSuffix + "-search";
    }

    public String writeAlias(String prefix) {
        return prefix + "-" + aliasSuffix + "-write";
    }

    public String physicalIndex(String prefix, int version) {
        return prefix + "-" + aliasSuffix + "-v" + version;
    }
}
