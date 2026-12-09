package com.mikkytrionze.churchmanagement.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Structural guards for the Liquibase changesets touched by the 009 PR findings. */
class LiquibaseChangelogSanityTest {

    private static final String LIQUIBASE_NS = "http://www.liquibase.org/xml/ns/dbchangelog";

    @Test
    void executable011DuplicatePrecheckRunsBeforeAnyUniqueKeyAndUsesDistinctIndexChecks() throws Exception {
        Document changelog = parse("/db/changelog/v2/011-church-parent-scoped-name-uniqueness.xml");
        List<Element> changeSets = elements(changelog, "changeSet");
        List<String> ids = changeSets.stream().map(element -> element.getAttribute("id")).toList();

        int precheckIndex = ids.indexOf("011-executable-parent-scoped-name-duplicate-precheck");
        int addUniqueIndex = ids.indexOf("011-add-church-parent-scoped-name-unique");
        assertTrue(precheckIndex >= 0, "Executable 011 duplicate precheck is missing");
        assertTrue(addUniqueIndex > precheckIndex,
                "Executable duplicate precheck must run before adding the unique constraint");

        Element precheck = changeSets.get(precheckIndex);
        Element preConditions = firstElement(precheck, "preConditions");
        assertEquals("HALT", preConditions.getAttribute("onFail"));
        Element sqlCheck = firstElement(preConditions, "sqlCheck");
        assertEquals("0", sqlCheck.getAttribute("expectedResult"));
        String checkSql = sqlCheck.getTextContent();
        assertTrue(checkSql.contains("GROUP BY parent_scope_id, normalized_name"));
        assertTrue(checkSql.contains("HAVING COUNT(*) > 1"));

        List<Element> allSqlChecks = elements(changelog, "sqlCheck");
        assertFalse(allSqlChecks.isEmpty());
        for (Element check : allSqlChecks) {
            String text = check.getTextContent();
            if (text.contains("information_schema.statistics")) {
                assertTrue(text.contains("COUNT(DISTINCT index_name)"),
                        "information_schema.statistics checks must count DISTINCT index_name: " + text);
                assertFalse(text.contains("COUNT(*)"),
                        "information_schema.statistics checks must not use COUNT(*): " + text);
            }
        }
    }

    @Test
    void masterChangelogIncludesOutboxChangesetExactlyOnce() throws Exception {
        String master = read("/db/changelog/db.changelog-master.xml");
        assertEquals(1, master.split("v2/013-church-admin-event-outbox\\.xml", -1).length - 1);
        assertEquals(1, master.split("v2/014-church-admin-outbox-claim-state\\.xml", -1).length - 1);
        assertTrue(master.contains("v2/011-church-parent-scoped-name-uniqueness.xml"));
    }

    @Test
    void legacy011IndexReconciliationUsesMetadataHaltTracksRollbackAndHasExplicitInverse() throws Exception {
        Document changelog = parse("/db/changelog/v2/011-church-parent-scoped-name-uniqueness.xml");
        List<Element> changeSets = elements(changelog, "changeSet");
        List<String> ids = changeSets.stream().map(element -> element.getAttribute("id")).toList();

        int legacyDropIndex = ids.indexOf("011-drop-global-church-name-unique");
        int reconciliationIndex = ids.indexOf("011-reconcile-legacy-global-church-name-unique");
        assertTrue(legacyDropIndex >= 0, "Applied legacy 011 drop changeSet must remain unchanged");
        assertTrue(reconciliationIndex > legacyDropIndex,
                "Legacy index reconciliation must be appended after the applied drop changeSet");

        Element reconciliation = changeSets.get(reconciliationIndex);
        Element preConditions = firstElement(reconciliation, "preConditions");
        assertEquals("HALT", preConditions.getAttribute("onFail"));

        List<Element> sqlChecks = elements(preConditions, "sqlCheck");
        Element cleanSchemaGuard = sqlChecks.stream()
                .filter(check -> "1".equals(check.getAttribute("expectedResult"))
                        && check.getTextContent().contains("DATABASECHANGELOG"))
                .findFirst().orElseThrow();
        String cleanSchemaSql = cleanSchemaGuard.getTextContent();
        assertTrue(cleanSchemaSql.contains("011-drop-global-church-name-unique"));
        assertTrue(cleanSchemaSql.contains("EXECTYPE = 'EXECUTED'"),
                "MARK_RAN must not be treated as a successfully executed legacy drop");

        Element singleIndexCheck = sqlChecks.stream()
                .filter(check -> "1".equals(check.getAttribute("expectedResult"))
                        && check.getTextContent().contains("COUNT(DISTINCT index_name)"))
                .findFirst().orElseThrow();
        String checkSql = singleIndexCheck.getTextContent();
        assertTrue(checkSql.contains("information_schema.statistics"));
        assertTrue(checkSql.contains("non_unique = 0"));
        assertTrue(checkSql.contains("column_name = 'name'"));

        Element ambiguousIndexCheck = sqlChecks.stream()
                .filter(check -> "0".equals(check.getAttribute("expectedResult")))
                .findFirst().orElseThrow();
        assertTrue(ambiguousIndexCheck.getTextContent().contains("COUNT(DISTINCT index_name) > 1"));

        assertEquals(1, elements(preConditions, "or").size(),
                "Single-index and clean-schema guards must be alternatives");

        String forwardSql = reconciliation.getTextContent();
        assertTrue(forwardSql.contains("liquibase_011_legacy_church_name_index"));
        assertTrue(forwardSql.contains("PREPARE"));
        assertTrue(forwardSql.contains("EXECUTE"));
        assertTrue(forwardSql.contains("DEALLOCATE PREPARE"));
        assertTrue(forwardSql.contains("ALTER TABLE churches DROP INDEX"));
        assertTrue(forwardSql.contains("IF(@legacy_church_name_index IS NULL"));

        Element rollback = firstElement(reconciliation, "rollback");
        String rollbackSql = rollback.getTextContent();
        assertTrue(rollbackSql.contains("ALTER TABLE churches ADD UNIQUE INDEX"));
        assertTrue(rollbackSql.contains("DELETE FROM liquibase_011_legacy_church_name_index"));
        assertTrue(rollbackSql.contains("IF(@tracking_table_exists = 0"));
    }

    @Test
    void assignment012SoftDeleteAwareUniquenessIsForwardOnlyWithExplicitInverse() throws Exception {
        Document changelog = parse("/db/changelog/v2/012-subchurch-admin-assignment-audit.xml");
        List<Element> changeSets = elements(changelog, "changeSet");
        List<String> ids = changeSets.stream().map(element -> element.getAttribute("id")).toList();

        int legacyUniqueIndex = ids.indexOf("012-add-active-assignment-uniqueness");
        int softDeleteIndex = ids.indexOf("012-use-soft-delete-aware-assignment-uniqueness-v2");
        assertTrue(legacyUniqueIndex >= 0, "Applied 012 assignment uniqueness changeSet must remain unchanged");
        assertTrue(softDeleteIndex > legacyUniqueIndex,
                "Soft-delete-aware assignment uniqueness must be appended after the applied changeset");

        Element softDeleteAware = changeSets.get(softDeleteIndex);
        assertEquals("HALT", firstElement(softDeleteAware, "preConditions").getAttribute("onFail"));
        String forwardSql = softDeleteAware.getTextContent();
        assertTrue(forwardSql.contains("status = 'ACTIVE' AND deleted = false"));
        assertTrue(forwardSql.contains("DROP INDEX uk_scaa_active_church_assignee"));
        assertTrue(forwardSql.contains("DROP COLUMN active_assignee_key"));
        assertTrue(forwardSql.contains("ADD UNIQUE INDEX uk_scaa_active_church_assignee (active_assignee_key)"));

        String rollbackSql = firstElement(softDeleteAware, "rollback").getTextContent();
        assertTrue(rollbackSql.contains("DROP INDEX uk_scaa_active_church_assignee"));
        assertTrue(rollbackSql.contains("DROP COLUMN active_assignee_key"));
        assertTrue(rollbackSql.contains("CASE WHEN status = 'ACTIVE' THEN"));
        assertTrue(rollbackSql.contains("ADD UNIQUE INDEX uk_scaa_active_church_assignee (active_assignee_key)"));
        assertFalse(rollbackSql.contains("deleted = false"));
    }

    @Test
    void changeset014AddsClaimColumnsRecoversLegacyExhaustedRowsAndIndexesLeases() throws Exception {
        Document changelog = parse("/db/changelog/v2/014-church-admin-outbox-claim-state.xml");
        List<Element> changeSets = elements(changelog, "changeSet");
        assertEquals(1, changeSets.size());
        assertEquals("014-add-church-admin-outbox-claim-state", changeSets.get(0).getAttribute("id"));
        assertEquals("MARK_RAN", firstElement(changeSets.get(0), "preConditions").getAttribute("onFail"));

        List<Element> columns = elements(changelog, "column");
        assertTrue(columns.stream().anyMatch(column -> "claimed_at".equals(column.getAttribute("name"))
                && "TIMESTAMP".equals(column.getAttribute("type"))));
        assertTrue(columns.stream().anyMatch(column -> "claimed_by".equals(column.getAttribute("name"))
                && "VARCHAR(128)".equals(column.getAttribute("type"))));
        assertTrue(elements(changelog, "createIndex").stream().anyMatch(index ->
                "idx_ca_outbox_claim_lease".equals(index.getAttribute("indexName"))));

        List<Element> sqlElements = elements(changelog, "sql");
        assertFalse(sqlElements.isEmpty(), "014 must contain a legacy exhausted-row recovery statement");
        String sql = sqlElements.get(0).getTextContent();
        assertTrue(sql.contains("status = 'FAILED'"));
        assertTrue(sql.contains("attempts >= 5"));
    }

    private Document parse(String resource) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // ASD-STE100: fail closed against XXE — changelogs contain no DOCTYPE,
        // so disallowing it keeps parsing green while blocking external entities.
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setExpandEntityReferences(false);
        factory.setNamespaceAware(true);
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            assertTrue(stream != null, "Missing changelog resource: " + resource);
            return factory.newDocumentBuilder().parse(stream);
        }
    }

    private String read(String resource) throws Exception {
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            assertTrue(stream != null, "Missing changelog resource: " + resource);
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private List<Element> elements(Document document, String localName) {
        return elements((Node) document, localName);
    }

    private List<Element> elements(Element parent, String localName) {
        return elements((Node) parent, localName);
    }

    private List<Element> elements(Node parent, String localName) {
        NodeList nodes = parent instanceof Document document
                ? document.getElementsByTagNameNS(LIQUIBASE_NS, localName)
                : ((Element) parent).getElementsByTagNameNS(LIQUIBASE_NS, localName);
        List<Element> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add((Element) nodes.item(i));
        }
        return result;
    }

    private Element firstElement(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS(LIQUIBASE_NS, localName);
        assertTrue(nodes.getLength() > 0, "Missing element: " + localName);
        return (Element) nodes.item(0);
    }
}
