# josm-openaddresses

JOSM plugin that loads [OpenAddresses](https://batch.openaddresses.io) addresses, parcels,
roads and buildings as reference layers alongside OpenStreetMap data.

## Usage

1. Zoom the map to the area of interest.
2. **Data → Download OpenAddresses data...**
3. Log in with your OpenAddresses account the first time.
4. Narrow the list with the **Addresses / Parcels / Roads / Buildings** toggles or the name
   filter, pick a source and download.

The data arrives as a new upload-blocked layer named `OpenAddresses: <source> <layer> (<name>)`.

| Layer | Geometry in JOSM |
|---|---|
| Addresses | Tagged nodes |
| Roads | Ways sharing nodes at common vertices |
| Parcels, Buildings | Closed ways; multipolygon relations when a feature has holes or several parts |

## Tag mapping

With **Convert attributes to OSM tags** ticked (the default), the OpenAddresses schema is
translated on import. Anything without an OSM equivalent is kept under an `oa:` prefix so it is
easy to spot and strip before data reaches OSM. Untick the box to keep the raw properties.

| Layer | OpenAddresses | OSM |
|---|---|---|
| Addresses | `number` | `addr:housenumber` |
| | `street` | `addr:street` |
| | `unit` | `addr:unit` |
| | `city` | `addr:city` |
| | `district` | `addr:county` (US), `addr:district` elsewhere |
| | `region` | `addr:state` (US, AU, BR, MX, IN, ...), `addr:province` elsewhere |
| | `postcode` | `addr:postcode` |
| | `id`, `accuracy`, `hash` | `oa:id`, `oa:accuracy`, `oa:hash` |
| Buildings | (always) | `building=yes` |
| | `height` (m) | `height` |
| | `levels` | `building:levels` |
| Parcels | `pid` | `ref` |
| | `owners` | `oa:owners` (names joined with `; `) |
| Roads | `classification` | `highway=*`; `highway=road` when missing or not an OSM class |
| | `name` | `name` |
| | `oneway` | `yes` → `oneway=yes`, `reverse` → `oneway=-1`, `no` → omitted |
| | `speed` (km/h) | `maxspeed`; converted back to `NN mph` in mph countries |
| | `surface` | `surface` (`paved` / `unpaved`) |
| | `zip_left`, `zip_right` | `postal_code` when equal, else `postal_code:left` / `postal_code:right` |
| | `addr_from_*`, `addr_to_*`, `id` | `oa:addr_from_*`, `oa:addr_to_*`, `oa:id` (zero ranges dropped) |

Values are not otherwise rewritten: street names keep the source's case and abbreviations.

## Comparing with OSM

With an OSM data layer and one or more OpenAddresses roads, addresses or buildings layers loaded,
open the **OpenAddresses validation** side panel and press **Run validations**. The button is shown
until a comparison has been run, and again once the compared layers are removed.
**Data → Compare OpenAddresses data with OSM** does the same, and the entry on an OpenAddresses
layer's right-click menu compares just that layer. Parcels are not compared.

| Group | Meaning |
|---|---|
| Road missing from OSM | Less than 20% of the OpenAddresses road has an OSM road alongside it |
| Road partly missing from OSM | 20–80% has an OSM road alongside it |
| Road name missing in OSM | The matching OSM road has no name |
| Road name differs | Names disagree after normalising case, abbreviations and punctuation |
| Road geometry differs | The two lines are more than 5 m apart on average |
| Addresses missing from OSM | No OSM object with the same house number and street nearby, grouped by street |
| Address street differs | Same house number within 30 m, but `addr:street` disagrees, grouped by street |
| Building missing from OSM | No OSM building overlaps the OpenAddresses footprint |

Selecting an entry selects the objects in both layers and highlights the OpenAddresses geometry.
Double-click (or **Zoom**) to zoom to it. **Copy to OSM** adds the missing roads, addresses or
building to the OSM layer as new, unconnected objects without their `oa:` tags; **Apply name** sets
the OSM road name or `addr:street` after letting you edit the suggested spelling; **Dismiss**
removes the entry. Edits go through undo/redo. Only features inside the OSM layer's downloaded
area are considered.

How roads are matched: each OpenAddresses segment is sampled every 10 m and matched to the nearest
drivable OSM highway within 15 m running within 30° of the same direction. A same-named OSM road
up to 40 m away also counts, so displaced roads show up under geometry, not as missing. OSM
footways, paths, cycleways, bridleways, pedestrian streets and steps are matched when no drivable
road is within reach, so a road that OSM has as a trail gets its name compared and is not reported
as missing; such entries are marked with the OSM class. Sidewalks and crossings are ignored. Route
labels such as `CORD 210` are compared with the OSM `ref`, and are not reported as name differences.

How addresses are matched: an OpenAddresses point is mapped when an OSM node, way or relation
has the same `addr:housenumber` and the same street within 150 m, or the same house number within
30 m when either side has no street. Addresses need **Convert attributes to OSM tags** on download.

How buildings are matched: a footprint is mapped when its centre falls inside an OSM building, or
an OSM building's centre falls inside it. Shape and size differences are not reported.

Geometry entries say which side has more vertices and whether the OSM way is unreviewed TIGER
data, but which line is correct needs checking against imagery.

Downloads require an OpenAddresses account. The login popup exchanges your credentials for a
two-day session token, stored in the `openaddresses.token` preference; the password itself is
never stored. The popup reappears when the session expires.

Downloaded job outputs are kept in the JOSM cache directory under `openaddresses/`.

## Build

```sh
./gradlew build            # compiles against josm-tested.jar, fetched on first run
./gradlew installPlugin    # copies build/libs/openaddresses.jar into ~/.local/share/JOSM/plugins
```

| Property | Default | Purpose |
|---|---|---|
| `-PjosmJar=` | downloaded `josm-tested.jar` | JOSM jar to compile against |
| `-PjosmPluginDir=` | `~/.local/share/JOSM/plugins` | `installPlugin` destination |
| `-PjavaToolchain=` | `25` | JDK used to build (bytecode targets Java 17) |
| `-PbuildDate=` | unset | ISO timestamp written to the manifest as `Plugin-Date` |

After installing, enable `openaddresses` under Preferences → Plugins and restart JOSM.

## Release

Set `version` in `build.gradle`, then push a tag with the same number (an optional `v` prefix is
allowed). GitHub Actions builds the jar, stamps `Plugin-Date` and attaches `openaddresses.jar` to a
new GitHub release.

## Layout

| File | Role |
|---|---|
| `OpenAddressesPlugin` | Entry point, registers the menu action |
| `DownloadAction` | Login, source listing and download orchestration |
| `SourceDialog` | Source picker with layer toggles and name filter |
| `LoginDialog` | Login popup and session token handling |
| `DownloadTask` | Background download + layer creation |
| `OpenAddressesApi` | `/api/login`, `/api/data` listing and `/api/job/:job/output/source.geojson.gz` download |
| `FeatureReader` | Line-delimited GeoJSON → `DataSet`, clipped to the view |
| `TagMapper` | OpenAddresses schema → OSM tags |
| `Layer`, `Source` | Layer types and listed datasets |
| `OpenAddressesLayer` | Upload-blocked layer that remembers its source |
| `conflate/RoadMatcher` | Samples OpenAddresses roads against OSM highways and builds the issue list |
| `conflate/AddressMatcher` | Matches address points to OSM `addr:*` objects by house number and street |
| `conflate/BuildingMatcher` | Matches building footprints to OSM buildings by centre containment |
| `conflate/RoadNames` | Name normalisation, route labels and OSM-style name suggestions |
| `conflate/ConflationDialog` | Side panel listing the issues |
| `conflate/Fixes` | Copy-to-OSM and apply-name commands |
| `conflate/Issue`, `conflate/Result` | One finding, and the outcome of a comparison |
| `conflate/CompareAction` | Runs the matchers for the loaded layers |

## License

[GPL v3](LICENSE)
