package org.openstreetmap.josm.plugins.openaddresses.conflate;

import java.util.List;

import org.openstreetmap.josm.data.Bounds;
import org.openstreetmap.josm.data.coor.LatLon;
import org.openstreetmap.josm.data.osm.DataSet;

/**
 * The parts of an OSM dataset that were actually downloaded.
 */
final class Areas {
    private final List<Bounds> downloaded;

    Areas(DataSet osm) {
        this.downloaded = osm.getDataSourceBounds();
    }

    boolean contains(double lat, double lon) {
        if (downloaded.isEmpty()) {
            return true;
        }
        LatLon position = new LatLon(lat, lon);
        for (Bounds bounds : downloaded) {
            if (bounds.contains(position)) {
                return true;
            }
        }
        return false;
    }
}
