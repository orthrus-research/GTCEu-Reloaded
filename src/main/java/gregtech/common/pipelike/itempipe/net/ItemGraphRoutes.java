package gregtech.common.pipelike.itempipe.net;

import gregtech.api.cover.Cover;
import gregtech.api.pipenet.engine.PipeNode;
import gregtech.api.pipenet.engine.Route;
import gregtech.api.pipenet.engine.RouteSearch;
import gregtech.api.unification.material.properties.ItemPipeProperties;
import gregtech.common.covers.CoverItemFilter;
import gregtech.common.covers.CoverShutter;
import gregtech.common.covers.ItemFilterMode;
import gregtech.common.pipelike.itempipe.tile.TileEntityItemPipe;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import org.jetbrains.annotations.Nullable;

/**
 * The inventories a face of an item pipe reaches where item pipes run on a graph, the least reluctant route first: a
 * route's reluctance is the sum of what its pipes say of themselves, and it passes what its slowest pipe is rated for.
 * Routes are looked for only as far as they are asked for, and are kept with the search they come from, which lasts
 * until the pipes of the network or their covers change.
 */
public final class ItemGraphRoutes {

    private static final EnumFacing[] FACES = EnumFacing.VALUES;

    private final RouteSearch search;
    private final PipeNode source;
    /** The face items come in by, which no route leads back out of; -1 for a pipe asked without a face. */
    private final int entry;

    private final List<ItemRoutePath> found = new ArrayList<>();
    private final List<ItemRoutePath> foundView = Collections.unmodifiableList(found);
    /** The next route of the search to look at. */
    private int next;

    private ItemGraphRoutes(RouteSearch search, PipeNode source, int entry) {
        this.search = search;
        this.source = source;
        this.entry = entry;
    }

    /** The routes from a face of a pipe, or from the pipe as a whole; null if the pipe is not in its graph. */
    public static @Nullable ItemGraphRoutes of(TileEntityItemPipe pipe, @Nullable EnumFacing facing) {
        PipeNode source = pipe.graphNode();
        if (source == null) return null;
        RouteSearch search = pipe.pipeGraph().routes(source);
        search.lastUsed = pipe.getWorld().getTotalWorldTime();
        ItemGraphRoutes[] bySide;
        if (search.memo instanceof ItemGraphRoutes[] kept) {
            bySide = kept;
        } else {
            bySide = new ItemGraphRoutes[FACES.length + 1];
            search.memo = bySide;
        }
        int side = facing == null ? FACES.length : facing.getIndex();
        ItemGraphRoutes routes = bySide[side];
        if (routes == null) {
            routes = new ItemGraphRoutes(search, source, facing == null ? -1 : side);
            bySide[side] = routes;
        }
        return routes;
    }

    /**
     * The route at {@code index}, or null when there is none: either the last one has been passed, or the network
     * changed while its routes were being read and these are {@link #stale()}, in which case what was found so far
     * is all this answers with.
     */
    public @Nullable ItemRoutePath get(int index) {
        while (found.size() <= index) {
            Route route = search.get(next, Long.MAX_VALUE);
            if (route == null) return null;
            next++;
            if (route.target == source && route.face == entry) continue; // not back into what the items came from
            ItemRoutePath path = path(route);
            if (path != null) found.add(path);
        }
        return found.get(index);
    }

    /** Whether the network has changed since these routes were begun, so that no more of them will be found. */
    public boolean stale() {
        return search.stale();
    }

    /** Every route, read to the end. */
    public List<ItemRoutePath> all() {
        while (get(found.size()) != null)
            ;
        return foundView;
    }

    /**
     * What a route means to items. Only the junctions on it are asked: the pipes of a run between two junctions are of
     * their kind, so no slower, and bear no cover, since a pipe with one is held as a junction.
     */
    private @Nullable ItemRoutePath path(Route route) {
        if (!(route.target.payload instanceof TileEntityItemPipe target)) return null;
        float rate = Float.POSITIVE_INFINITY;
        List<Predicate<ItemStack>> gates = new ArrayList<>(0);
        for (int place = route.end(); place >= 0; ) {
            if (!(search.pipe(place).payload instanceof TileEntityItemPipe entered)) return null;
            rate = Math.min(rate, entered.getNodeData().getTransferRate());
            int before = search.before(place);
            if (before >= 0) {
                if (!(search.pipe(before).payload instanceof TileEntityItemPipe left)) return null;
                gate(gates, left, search.leftBy(place), false);
                gate(gates, entered, search.enteredBy(place), true);
            }
            place = before;
        }
        int reluctance = (int) Math.min(Integer.MAX_VALUE, route.cost);
        return new ItemRoutePath(
                target, FACES[route.face], route.pipes, new ItemPipeProperties(reluctance, rate), gates);
    }

    /**
     * Adds what a cover on a face between two pipes lets by. A closed shutter lets nothing by. A filter looks at the
     * items leaving its pipe unless it is set to look only at those coming in, and the other way about; how it is set
     * is read whenever an item is offered, so setting it another way takes effect at once.
     */
    private static void gate(List<Predicate<ItemStack>> gates, TileEntityItemPipe pipe, int face, boolean entering) {
        Cover cover = pipe.getCoverableImplementation().getCoverAtSide(FACES[face]);
        if (cover instanceof CoverShutter shutter) {
            gates.add(stack -> !shutter.isWorkingEnabled());
        } else if (cover instanceof CoverItemFilter filter) {
            ItemFilterMode looksAway = entering ? ItemFilterMode.FILTER_EXTRACT : ItemFilterMode.FILTER_INSERT;
            gates.add(stack -> filter.getFilterMode() == looksAway || filter.testItemStack(stack));
        }
    }
}
