# Pipe networks: what holds and what changed

Cables, item pipes, laser pipes and optical pipes find where to send what they carry on a
pipe graph: one graph for each kind of pipe in each dimension, made of the pipes whose tiles
are loaded. A pipe enters its graph when its tile loads, with the faces it was saved with, and
leaves when its tile unloads or is removed. A graph is never saved. Fluid pipes join no graph:
each keeps its own tanks and hands fluid on to its neighbours.

This replaces the pipe nets (`PipeNet`, `WorldPipeNet` and each family's net and walker), which
are removed. The sections below say what a machine, a cover or an addon beside a pipe can rely
on, what behaves differently from the pipe nets, what became of their saved files, and which
classes an addon has to stop using.

## What a neighbour can rely on

- A pipe offers the same capabilities on its faces as before: energy containers on cables, item
  handlers on item pipes, fluid handlers on fluid pipes, laser containers on laser pipes, and
  data access and computation providers on optical pipes. Registered blocks and tiles, material
  and pipe type identities, enum ordering, cover wrappers and tile NBT are unchanged.
- What is offered at a face is delivered during the call, and what was not taken comes back.
  A simulated insert moves nothing.
- A cable holds no energy. A packet loses the loss of every cable on its route, a route that
  would lose all of a packet's voltage is not served, a machine takes its amperes once per
  tick, and energy never returns to the machine it came from. Voltage or amperes above a
  cable's rating still arrive and heat the cable as before.
- An item pipe passes its rating each second and returns the rest. Covers on the pipes of a
  route are asked as before: a filter looks at what leaves its own pipe, a closed shutter stops
  everything beyond it, and what is stopped on the route to an inventory does not go another
  way round to it. A blocked face takes nothing in and still lets items out.
- Laser lines run straight and optical cables join two neighbours. A request at one end is
  answered by the machine at the other during the call, and an answer lights the line for five
  seconds, lit anew at most once a second.
- Paint tells pipes apart to the eye and parts no routes. What is shown or lit for a whole line
  of pipes, such as a central monitor's readings or a beam line's glow, stops where the colour
  changes.
- A machine or inventory placed beside a pipe is found on the next tick when its placing
  notifies the pipe, and within 200 ticks when it does not, as when a tile starts to offer a
  capability without a block update.
- A world loads and unloads in cubes of sixteen blocks a side under Cubature, and in chunks
  otherwise. A pipe at the edge of one is told when the cube or chunk beside it loads or is
  about to unload, above and below as well as to the sides: it looks at the tile that loaded,
  and a route that ended in a machine there ends with the unloading and is found again in the
  tick of the loading. Nothing is handed to a tile that has unloaded. The pipes of a cube or
  chunk that unloads are out of every route from that moment, before the game tells them at
  its next update of tiles. A pipe reads no redstone signal from a side that is not loaded
  and tells that side of no change, either of which would load it, and does both once it
  loads.
- Runtime-added cover ordinals and saved selections are kept (see
  [runtime cover transfer modes](#runtime-cover-transfer-modes)).
- Fluid pipes keep their storage, distribution cadence, channels and hazards.
- Pipes of different families do not open their faces to each other, as before, unless an addon
  brings a family that asks to join one of these
  ([a pipe family of an addon](#a-pipe-family-of-an-addon)).

## What behaves differently from the pipe nets

Each of these was decided on as a change. The old figures are given so that a pack or an addon
that leaned on them can tell.

| Change | Now | Before |
| --- | --- | --- |
| Routes across a mesh of cables | The route that loses least. In an 8 by 8 mesh losing one volt a cable, a machine three cables from its generator loses 3 V, and one at the far corner loses 15 V. Along the side of a 32 by 32 mesh at 512 V the far machine gets 480 V | One winding route through the mesh: the same two machines lost 17 V and 47 V, and the machine along the side of the 32 by 32 mesh got nothing |
| Routes of item pipes in a ring | The least reluctant way round, however many pipes it crosses, and inventories are served in the order of that reluctance | The way with the fewest pipes, counted at its own reluctance: an inventory two pipes away past a restrictive pipe came after one that the long way round put it before |
| Machines or inventories whose routes cost the same | Served in the order of what their routes cost, then of how many pipes they cross, then of the position of the pipe they stand at (x, then y, then z), then of the face. Of a machine down a west branch and one down a north branch equally far, the west one is served | The order in which the net's walk met them: of the same two, the north one |
| What a cable reads | Amperes and volts averaged over the last twenty ticks, whenever read | A reading also depended on when the cable was last read or crossed: a cable looked at once ten ticks after a burst of 4 A still showed 0.2 A twenty-five ticks after it. A cable whose chunk had been unloaded and loaded again, or that was put back after being broken, could read no current while current crossed it |
| A machine or inventory that changes the network while taking its share of one call | The rest of the call follows the routes as they are after the change. A machine beyond a cable broken during the call gets nothing more, and the call answers with the amperes taken this side of the gap | The rest of the call went on down the routes as they were when it began, and so delivered once more across the gap |
| A central monitor reading the cables behind it | Reads the cables that are loaded | Loaded the chunks of every cable of the net to read them |

A stack that a conveyor shares evenly among inventories still goes to the inventories reached
when the insert began. Of two ends of a beam line equally far, the one behind the earlier face
answers, as before.

## Saved files of the pipe nets

The pipe nets saved their layout in the world's `data` folders: `gregtech.e_net` and
`gregtech.fluid_pipe_net` (with the dimension number appended outside the overworld), and
`gregtech.item_pipe_net`, `gregtech.laser_pipe_net` and `gregtech.optical_pipe_net` in each
dimension's own `data` folder. These files are no longer read or written. A world saved by an
earlier version loads as it is: every pipe's tile carries its faces, paint, covers and, for
fluid pipes, its tanks, and the graphs are made from the tiles as they load. The old files are
left where they are and can be deleted.

Before downgrading, keep a full copy of the save. An earlier version reads its old files, which
no longer describe pipes placed, removed or reconnected since the upgrade.

## Removed and changed classes

An addon that extends or calls these has to be rebuilt against the pipe graphs; a binary that
links them does not load with this version. That includes addons that bring a pipe family of
their own on top of `PipeNet` and `WorldPipeNet`, such as Susy-Core's tankless fluid pipes;
[a pipe family of an addon](#a-pipe-family-of-an-addon) says what each of their classes becomes.

- Removed: `gregtech.api.pipenet.PipeNet`, `WorldPipeNet`, `PipeNetWalker`, `Node`,
  `tickable.TickableWorldPipeNet` and `TickableWorldPipeNetEventHandler`; the cable family's
  `EnergyNet`, `WorldENet`, `EnergyNetWalker`, `EnergyNetHandler`, `EnergyRoutePath`,
  `AveragingPerTickCounter` and `PerTickLongCounter`; the item family's `ItemPipeNet`,
  `WorldItemPipeNet`, `ItemNetWalker` and `ItemRouteCache`; `FluidPipeNet` and
  `WorldFluidPipeNet`; and the beam, laser and optical nets and walkers (`BeamPipeNet`,
  `WorldBeamPipeNet`, `BeamNetWalker` and their laser and optical subclasses).
- `BlockPipe` and its subclasses have two type parameters, the pipe type and its node data; the
  net type is gone, and with it `getWorldPipeNet`, `observedNeighborChange`,
  `updateActiveNodeStatus` and `onActiveModeChange`.
- `TileEntityBeamPipe` and `BeamNetHandler` lose their net type parameter, and the handlers of
  item, laser and optical pipes are made from the pipe and the face alone.
- `TileEntityCable.getEnergyNet`, `TileEntityItemPipe.getItemPipeNet`,
  `TileEntityFluidPipe.getFluidPipeNet`, `TileEntityLaserPipe.getLaserPipeNet` and
  `TileEntityOpticalPipe.getOpticalPipeNet` are gone, with every `checkNetwork`.

What takes their place:

- `gregtech.api.pipenet.engine` holds the graph: `PipeGraph`, `PipeNode`, `PipeGroup`, `Route`,
  `RouteSearch` and `Run`. It names no game types, so it can be read and tested on its own.
- `WorldPipeGraphs.graph(world, pipeTypeClass)` gives the graph of a kind of pipe in a world;
  null on the client and in a world that keeps no data, such as the one a preview is drawn from.
- `TileEntityPipeBase` enters its pipe in the graph and keeps it told. A pipe family overrides
  `isGraphEndpoint(face)` to say where a route can end, `graphWeight()` for what crossing the
  pipe costs a route, `graphKind()` for what makes two pipes the same to whatever is kept for a
  whole stretch of them, `coversShapeRoutes()` if covers decide what its routes let by, and
  `joinsGraph()` to keep out of the graphs as fluid pipes do. `graphNode()`, `pipeGraph()` and
  `forEachPaintedAlike` read the pipe's place in its graph.

## A pipe family of an addon

A family is told from every other by the enum of its pipe types, and each family has a graph of
its own in each dimension. The build compiles such a family the way an addon does, against the
published artifact and from a package of its own, and the tests run it beside this mod's pipes:
`src/consumer/java/com/example/gtaddon/pipes` holds fluid pipes that keep no tank and hand what
they are offered straight to the nearest tank their network reaches. It is a pattern to copy,
not a shipped block.

What the classes of a family built on the pipe nets become:

| On the pipe nets | Now |
| --- | --- |
| A `WorldPipeNet` subclass and its saved data | Nothing to write. `pipeGraph()` on the tile, or `WorldPipeGraphs.graph(world, pipeTypeClass)`, gives the family's graph, which is never saved |
| A `PipeNet` subclass holding the node data of each pipe | The tile's `getNodeData()`. `graphKind()` hands it to the graph, and pipes whose kinds are equal stand in one run, so the node data needs an `equals` that compares values; data that is equal only to itself makes every pipe a junction |
| A `PipeNetWalker` subclass that collects routes | `pipeGraph().routes(graphNode())`, asked for anew on every use. `RouteSearch.get(index, bound)` gives the routes in order of cost and looks for them only as far as it is asked; `graphWeight()` on the tile says what crossing a pipe costs |
| A route class holding the least rating of the pipes on a route, and what covers let by | Read from the search once and kept in `Route.memo`: from `route.end()` back by `RouteSearch.before(place)`, with `pipe(place)` for each junction and `leftBy(place)` and `enteredBy(place)` for the faces between two of them. Only junctions need asking: the pipes of a run are of the kind of the junctions at its ends and bear no cover when `coversShapeRoutes()` answers true. A route and its memo are made anew whenever a pipe or a cover of its network changes |
| A handler that hands on what is offered at a face | The same, made from the pipe and the face and returned from `getCapabilityInternal`; it skips the route that ends at the face it was filled through |
| The walker's test for where a route ends | `isGraphEndpoint(face)` on the tile. The graph is told when a face opens or shuts, when the block beside it changes and when the cube or chunk beside it loads or unloads, and looks again every 200 ticks |
| A block class with three type parameters | Two: the pipe type and its node data |
| Mixins into `TileEntityPipeBase.setConnection` and into a block's `canPipesConnect` that let pipes of two families open to each other, and an interface added to `IPipeTile` for them to ask | `getCarriedCapability()` or `joinsOtherFamily(side, other)` on the tile, as below. The Mixins are to be deleted: what they matched in `setConnection` is no longer there, and a pipe of another family is no longer put to `canPipesConnect` |

Pipes of two families stay shut to each other unless both would open. A pipe says what it hands
to pipes of other families by naming a capability in `getCarriedCapability()`; two pipes that
name the same one can open the faces between them, and each is then to the other what a machine
with that capability is. Fluid pipes name the fluid handler capability, so a family that names
it joins fluid pipes with no Mixin into either. Cables, item pipes, laser pipes and optical
pipes name nothing and join only their own. A family that is choosier overrides
`joinsOtherFamily(side, other)`; both pipes are asked before either face opens.
`BlockPipe.canJoinPipe` gives the answer for two pipes side by side, of one family or two.

An addon that subclasses a pipe block needs CTM on its compile classpath, because the blocks
implement its `IFacade`.

## Validation scope

Built-in transport and client/server synchronization are covered by the current
[release validation](pre-delivery-qualification.md). Its runtime versions and artifact identity
define the supported baseline. Optional cover modes and other addon behavior require separate
tests with those addons installed.

## Exact-batch accounting and handler limits

Ordinary covers keep the existing transfer-before-refill order. A cover first observed
at timer phase zero can spend its constructor allowance and receive the next allowance
at the end of that same tick. This startup burst is preserved. Source exact arms reserve
an unused allowance once when banking it, so repeated five-tick retries cannot bank the
same allowance again. Both timer phases zero and one are regression fixtures.

Exact destination credit starts on the first observed path rate, using the remaining
current allowance. It does not accrue unseen world history. Its capacity retains the
largest observed configured batch plus one rate window of headroom. Actual outgoing
amounts debit every existing ingress rate bucket; zero transfers change no credit.
Simulation does not consume the live arm buffer, inventories or distribution state.

Forge item handlers do not offer a universal transaction across arbitrary endpoints.
A handler can disagree with its simulation. Rejected extracted items are restored to
the source where possible; leftovers return to the owning caller or a carrying
`ItemTransferException`, and world-aware callers drop them at their own position.
This preserves ownership without promising atomic rollback of arbitrary addon effects.

Built-in fluid distribution withdraws from its source before committing to a destination.
When a destination returns normally, the reported unaccepted remainder returns to the
source tank; a remainder that no longer fits is retained in saved fluid records. The
per-pass allowance limits the total accepted amount, including minimum rounded shares.

If a destination throws during its real fill, the caller cannot tell how much the
destination accepted. The pipe does not return the uncertain withdrawal to circulation.
It records the maximum uncertain amount, fluid identity, source channel, destination
face and exception type, marks its chunk dirty and logs the record. Once the record is
stored the exception goes no further; an `Error` is rethrown. Automatic distribution from
that pipe pauses until an administrator investigates. This is an uncertainty record, not a claim that the amount is recoverable.
Other fluid already in the pipe remains accessible through the ordinary capabilities.
Exceptions before a successful source drain returns and arbitrary simulation side effects
are outside this transaction boundary.

Use a tricorder to identify the paused pipe. A permission-level 4 server operator can run
`/gt fluid-reconcile <x> <y> <z> [dim] inspect`, compare the record with the
destination and server log, then run `/gt fluid-reconcile <x> <y> <z> [dim] clear acknowledge`
at the same coordinates after deciding how to reconcile the discrepancy. `dim` is the
integer dimension id; without it the command targets the sender's own dimension. The
command never loads a dimension: naming one that is not loaded is an error. It looks worlds
up with `DimensionManager.getWorld` deliberately, because `MinecraftServer.getWorld`
initializes an unloaded dimension as a side effect. Relative `~` coordinates resolve from
the sender's position in the sender's own dimension, so they are rejected when an explicit
`dim` is given; use absolute coordinates there.
Acknowledgement logs the old record
and lifts this pipe's distribution pause; it never creates or restores fluid. A
destination can remain unavailable after an exception, including when a P2P handler
retains a recursion guard. Repair or reset the affected destination before expecting
flow to resume. Acknowledgement does not reset third-party handler state or verify
how much fluid the destination accepted.
The chunk must already be loaded. Removing the pipe destroys its tile-local record;
the server log records the removal. Normal saves and reloads retain the record, but a
crash can occur before the dirty chunk reaches disk. Older versions do not preserve the
new record on rewrite; resolve it before downgrading. These measures cannot make an
arbitrary third-party fill atomic or establish crash-atomic cross-chunk transactions.

## Runtime cover transfer modes

Robotic arms and fluid regulators share `TransferMode`. Its three declared constants
retain their original ordinals. `TransferMode.VALUES` retains its public static array
descriptor; its field changes from `final` to `volatile` so the owner can refresh the
snapshot after a supported enum extension. Existing compiled `GETSTATIC` consumers
continue to link. Saved and packet ordinals are unchanged.

The selected SussyPatches extension appends its fourth mode to the enum's synthetic
values array in a merged class initializer, after the original public snapshot was
created. Forge/Cleanroom enum helpers maintain the synthetic array and JVM enum
caches, but do not repair arbitrary owner-defined array aliases. GT refreshes its
snapshot at the end of initialization, post-initialization and load-complete. It
does not force the enum to load during construction or pre-initialization. Owned
arm/regulator NBT and synchronization readers obtain current runtime values through
`byOrdinal`, which also refreshes the public snapshot. Invalid ordinals still fail.

An external raw field read before the first owned refresh may observe the original
snapshot. An external caller retaining an old array keeps that old array; its size
cannot change. An addon extending the enum later must refresh the owner snapshot
before relying on raw field consumers. Dynamic ordinal decoding does not promise
that arbitrary additions after javac switch maps initialize have operational cover
behavior, or change the existing byte-sized packet ordinal format. This correction
adds no fourth-mode implementation, dependency or Mixin. Native qualification still
requires NBT and packet roundtrips with the installed enum-extension addon.
