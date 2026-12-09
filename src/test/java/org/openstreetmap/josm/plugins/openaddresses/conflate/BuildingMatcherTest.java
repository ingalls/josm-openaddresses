package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.data.osm.Node;
import org.openstreetmap.josm.data.osm.OsmPrimitive;
import org.openstreetmap.josm.data.osm.Relation;
import org.openstreetmap.josm.data.osm.RelationMember;
import org.openstreetmap.josm.data.osm.Way;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.spi.preferences.MemoryPreferences;

class BuildingMatcherTest {
    private static final double LAT = 39.0;
    private static final double LON = -108.0;
    private static final double M_LAT = 1 / 110_540.0;
    private static final double M_LON = 1 / (111_320 * Math.cos(Math.toRadians(LAT)));

    @BeforeAll
    static void preferences() {
        Config.setPreferencesInstance(new MemoryPreferences());
    }

    private static Way ring(DataSet ds, double east, double north, double width, double height) {
        Way way = new Way();
        for (double[] corner : new double[][] {{0, 0}, {width, 0}, {width, height}, {0, height}}) {
            Node node = new Node(new LatLon(LAT + (north + corner[1]) * M_LAT, LON + (east + corner[0]) * M_LON));
            ds.addPrimitive(node);
            way.addNode(node);
        }
        way.addNode(way.firstNode());
        ds.addPrimitive(way);
        return way;
    }

    private static Way building(DataSet ds, double east, double north, double width, double height) {
        Way way = ring(ds, east, north, width, height);
        way.put("building", "yes");
        return way;
    }

    @Test
    void flagsBuildingsWithoutAnOsmFootprint() {
        DataSet osm = new DataSet();
        DataSet oa = new DataSet();

        building(osm, 0, 0, 20, 10);
        building(oa, 3, 2, 20, 10);

        building(osm, 100, 0, 10, 10);
        building(oa, 111, 0, 10, 10);

        ring(osm, 200, 0, 30, 30).put("landuse", "residential");
        Way shed = building(oa, 210, 10, 5, 4);

        Relation courtyard = new Relation();
        courtyard.setMembers(List.of(
            new RelationMember("outer", ring(oa, 300, 0, 40, 40)),
            new RelationMember("inner", ring(oa, 315, 15, 10, 10))));
        courtyard.setKeys(Map.of("type", "multipolygon", "building", "yes", "oa:hash", "abc"));
        oa.addPrimitive(courtyard);

        Result result = BuildingMatcher.match(oa, osm, null);

        assertEquals(4, result.compared());
        assertEquals(1, result.matched());
        assertEquals(3, result.issues().size());
        assertEquals(List.<OsmPrimitive>of(courtyard), result.issues().get(0).oa());
        assertEquals(1600, result.issues().get(0).length(), 20);
        Issue small = result.issues().get(2);
        assertEquals(List.<OsmPrimitive>of(shed), small.oa());
        assertEquals(20, small.length(), 1);

        Fixes.copyToOsm(result.issues().get(0), osm).executeCommand();
        Relation copied = (Relation) osm.getPrimitiveById(courtyard);
        assertNotNull(copied);
        assertEquals(Map.of("type", "multipolygon", "building", "yes"), copied.getKeys());
        assertEquals(2, copied.getMembersCount());
        assertEquals(5, copied.getMember(0).getWay().getNodesCount());

        assertEquals(2, BuildingMatcher.match(oa, osm, null).issues().size());
    }
}
