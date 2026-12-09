package org.openstreetmap.josm.plugins.openaddresses.conflate;

import java.util.List;

/**
 * Outcome of comparing one OpenAddresses layer with OSM.
 *
 * @param compared OpenAddresses features that were inside the downloaded OSM area
 * @param matched how many of those have an OSM counterpart
 */
public record Result(List<Issue> issues, int compared, int matched) {
}
