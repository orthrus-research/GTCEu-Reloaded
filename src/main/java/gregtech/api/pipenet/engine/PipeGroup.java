package gregtech.api.pipenet.engine;

/**
 * The pipes joined to one another, as found by the last search that started among them. A group is never repaired:
 * a change to its pipes or joins marks it stale, and the next search from one of its pipes finds that pipe's group
 * afresh. A stale group may have covered pipes that are no longer joined; nothing reads it for that.
 *
 * <p>A group also lets a search see cheaply that nothing has changed anywhere near it: only when its group is stale
 * or was touched does a search look at the pipes it has reached.
 */
public final class PipeGroup {

    /** Whatever the owner of the graph keeps for the group, such as what it carried lately; lost with the group. */
    public Object payload;

    /** Set when a pipe or a join of this group changed. */
    boolean stale;
    /** The graph's count of changes when a pipe of this group was last touched. */
    long touched;
    /** How many pipes the group had when it was found. */
    int size;

    PipeGroup() {}

    /** How many pipes the group had when it was found. */
    public int size() {
        return size;
    }
}
