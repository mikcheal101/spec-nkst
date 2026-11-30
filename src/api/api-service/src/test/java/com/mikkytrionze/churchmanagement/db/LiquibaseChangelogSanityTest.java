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
        assertTrue(master.contains("v2/011-church-parent-scoped-name-uniqueness.xml"));
    }

    private Document parse(String resource) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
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
        NodeList nodes = document.getElementsByTagNameNS(LIQUIBASE_NS, localName);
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
