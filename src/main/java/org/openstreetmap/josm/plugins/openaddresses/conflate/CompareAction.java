package org.openstreetmap.josm.plugins.openaddresses.conflate;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JOptionPane;

import org.openstreetmap.josm.actions.JosmAction;
import org.openstreetmap.josm.data.osm.DataSet;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.PleaseWaitRunnable;
import org.openstreetmap.josm.gui.layer.OsmDataLayer;
import org.openstreetmap.josm.gui.progress.ProgressMonitor;
import org.openstreetmap.josm.plugins.openaddresses.OpenAddressesLayer;
import org.openstreetmap.josm.plugins.openaddresses.OpenAddressesPlugin;

/**
 * Compares OpenAddresses roads, addresses and buildings layers with the OSM data layer and
 * lists the differences.
 */
public class CompareAction extends JosmAction {
    private final transient OpenAddressesLayer fixedLayer;

    public CompareAction() {
        this(null);
    }

    public CompareAction(OpenAddressesLayer layer) {
        super(
            tr("Compare OpenAddresses data with OSM"),
            "dialogs/validator",
            tr("Find roads, addresses and buildings that are missing or different in OSM"),
            null,
            layer == null,
            "openaddresses/compare",
            false
        );
        this.fixedLayer = layer;
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        run(fixedLayer != null ? List.of(fixedLayer) : comparableLayers());
    }

    /**
     * Compares every loaded OpenAddresses roads, addresses and buildings layer with OSM.
     */
    public static void runAll() {
        run(comparableLayers());
    }

    private static void run(List<OpenAddressesLayer> layers) {
        if (layers.isEmpty()) {
            message(tr("Download an OpenAddresses roads, addresses or buildings layer first."));
            return;
        }
        OsmDataLayer osm = findOsmLayer();
        if (osm == null) {
            message(tr("Download OSM data for the area first."));
            return;
        }
        MainApplication.worker.submit(new CompareTask(layers, osm));
    }

    static List<OpenAddressesLayer> comparableLayers() {
        return MainApplication.getLayerManager().getLayersOfType(OpenAddressesLayer.class).stream()
            .filter(OpenAddressesLayer::isComparable).toList();
    }

    static OsmDataLayer findOsmLayer() {
        OsmDataLayer edit = MainApplication.getLayerManager().getEditLayer();
        if (edit != null && !(edit instanceof OpenAddressesLayer)) {
            return edit;
        }
        List<OsmDataLayer> layers = MainApplication.getLayerManager().getLayersOfType(OsmDataLayer.class);
        return layers.stream().filter(l -> !(l instanceof OpenAddressesLayer)).findFirst().orElse(null);
    }

    static Result compare(OpenAddressesLayer layer, DataSet osm, ProgressMonitor monitor) {
        DataSet oa = layer.getDataSet();
        return switch (layer.getSource().layer()) {
            case ROADS -> RoadMatcher.match(oa.getWays(), osm, monitor);
            case ADDRESSES -> AddressMatcher.match(oa.getNodes(), osm, monitor);
            case BUILDINGS -> BuildingMatcher.match(oa, osm, monitor);
            default -> new Result(List.of(), 0, 0);
        };
    }

    private static void message(String text) {
        JOptionPane.showMessageDialog(MainApplication.getMainFrame(), text, tr("OpenAddresses"),
            JOptionPane.INFORMATION_MESSAGE);
    }

    private static final class CompareTask extends PleaseWaitRunnable {
        private final List<OpenAddressesLayer> layers;
        private final OsmDataLayer osm;
        private Result result;

        CompareTask(List<OpenAddressesLayer> layers, OsmDataLayer osm) {
            super(tr("Comparing OpenAddresses data with OSM"));
            this.layers = layers;
            this.osm = osm;
        }

        @Override
        protected void realRun() {
            List<Issue> issues = new ArrayList<>();
            int compared = 0;
            int matched = 0;
            for (OpenAddressesLayer layer : layers) {
                progressMonitor.indeterminateSubTask(tr("Comparing {0}", layer.getName()));
                Result part = compare(layer, osm.getDataSet(), progressMonitor);
                if (part == null) {
                    return;
                }
                issues.addAll(part.issues());
                compared += part.compared();
                matched += part.matched();
            }
            result = new Result(issues, compared, matched);
        }

        @Override
        protected void finish() {
            if (result == null) {
                return;
            }
            ConflationDialog dialog = OpenAddressesPlugin.getConflationDialog();
            if (dialog != null) {
                dialog.setResult(result, layers, osm);
                dialog.showDialog();
                dialog.unfurlDialog();
            }
        }

        @Override
        protected void cancel() {
            // the matchers poll the progress monitor
        }
    }
}
