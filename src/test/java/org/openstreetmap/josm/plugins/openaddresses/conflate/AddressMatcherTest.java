package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openstreetmap.josm.command.Command;
import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.DataSource;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.Way;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.spi.preferences.MemoryPreferences;

class AddressMatcherTest {
    private static final double LAT = 39.0;
    private static final double LON = -108.0;
    private static final double M_LAT = 1 / 110_540.0;
    private static final double M_LON = 1 / (111_320 * Math.cos(Math.toRadians(LAT)));

    @BeforeAll
    static void preferences() {
        Config.setPreferencesInstance(new MemoryPreferences());
    }

    private static Node address(DataSet ds, String number, String street, double east, double north) {
        Node node = new Node(new LatLon(LAT + north * M_LAT, LON + east * M_LON));
        node.put("addr:housenumber", number);
        if (street != null) {
            node.put("addr:street", street);
        }
        ds.addPrimitive(node);
        return node;
    }

    private static Issue only(Result result, Issue.Type type) {
        List<Issue> issues = result.issues().stream().filter(i -> i.type() == type).toList();
        assertEquals(1, issues.size(), type + " in " + result.issues());
        return issues.get(0);
    }

    @Test
    void flagsMissingAddressesAndDifferingStreets() {
        DataSet osm = new DataSet();
        DataSet oa = new DataSet();

        address(osm, "101", "Main Street", 0, 0);
        address(oa, "101", "MAIN ST", 60, 10);

        Way building = new Way();
        for (double[] corner : new double[][] {{200, 0}, {220, 0}, {220, 20}, {200, 0}}) {
            Node node = new Node(new LatLon(LAT + corner[1] * M_LAT, LON + corner[0] * M_LON));
            osm.addPrimitive(node);
            building.addNode(node);
        }
        building.setKeys(Map.of("building", "yes", "addr:housenumber", "12A;12b", "addr:street", "Aspen Avenue"));
        osm.addPrimitive(building);
        address(oa, "12 B", "ASPEN AVE", 215, 5);

        address(osm, "7", null, 400, 0);
        address(oa, "7", "ELM CT", 405, 0);

        Node arpor = address(osm, "20", "Arpor Lane", 600, 0);
        Node arpor2 = address(osm, "22", "Arpor Lane", 620, 0);
        address(oa, "20", "ARBOR LN", 603, 2);
        address(oa, "22", "ARBOR LN", 623, 2);

        address(osm, "300", "Far Road", 800, 0);
        address(oa, "300", "OTHER RD", 900, 0);
        address(oa, "302", "OTHER RD", 920, 0);
        address(oa, "5", "LONE ST", 1200, 0);
        address(oa, "", "LONE ST", 1210, 0);

        Result result = AddressMatcher.match(oa.getNodes(), osm, null);

        assertEquals(8, result.compared());
        assertEquals(3, result.matched());

        List<Issue> missing = result.issues().stream().filter(i -> i.type() == Issue.Type.ADDRESS_MISSING).toList();
        assertEquals(List.of("OTHER RD", "LONE ST"), missing.stream().map(Issue::oaName).toList());
        assertEquals(2, missing.get(0).oa().size());

        Issue street = only(result, Issue.Type.ADDRESS_STREET);
        assertEquals("ARBOR LN", street.oaName());
        assertEquals("Arpor Lane", street.osmName());
        assertEquals(2, street.oa().size());
        assertEquals(Set.of(arpor, arpor2), Set.copyOf(street.osm()));

        Fixes.applyName(street, RoadNames.suggest(street.oaName())).executeCommand();
        assertEquals("Arbor Lane", arpor.get("addr:street"));
        assertEquals("Arbor Lane", arpor2.get("addr:street"));

        Node lone = (Node) missing.get(1).oa().get(0);
        lone.put("oa:hash", "abc");
        Command copy = Fixes.copyToOsm(missing.get(1), osm);
        copy.executeCommand();
        Node copied = (Node) osm.getPrimitiveById(lone);
        assertEquals(Map.of("addr:housenumber", "5", "addr:street", "Lone Street"), copied.getKeys());
    }

    @Test
    void ignoresAddressesOutsideTheDownloadedArea() {
        DataSet osm = new DataSet();
        osm.addDataSource(new DataSource(
            new Bounds(LAT - 100 * M_LAT, LON - 100 * M_LON, LAT + 100 * M_LAT, LON + 100 * M_LON), "test"));
        DataSet oa = new DataSet();
        address(oa, "1", "INSIDE RD", 50, 50);
        address(oa, "2", "OUTSIDE RD", 500, 500);

        Result result = AddressMatcher.match(oa.getNodes(), osm, null);

        assertEquals(1, result.compared());
        assertEquals(List.of("INSIDE RD"), result.issues().stream().map(Issue::oaName).toList());
    }
}
