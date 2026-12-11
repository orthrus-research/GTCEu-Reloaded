# Pipe helpers and ownership

Pipes use the existing Minecraft, Forge and GregTech capability and persistence APIs.
The table identifies which component owns each behavior and the constraints for extending it.

| Responsibility | Owner | Extension constraints |
| --- | --- | --- |
| Neighbor discovery and endpoints | `INeighborCache`, `IPipeTile`, `TileEntityPipeBase.isGraphEndpoint`, Forge item/fluid capabilities and GregTech energy/data capabilities | Preserve concrete handler contracts and operation-time cover checks. |
| Joins, routes and what is kept for them | `gregtech.api.pipenet.engine` (`PipeGraph`, `RouteSearch`, `Run`) | The engine names no game types. Routes are found when asked for and dropped when the pipes they cross change. |
| Graph lifetime | `WorldPipeGraphs`, `PipeGraphEvents` and the tile's load, unload and removal hooks | A graph is made of loaded pipes and is never saved. Avoid duplicate tickers, chunk loaders or persistence services. |
| Pipe state on disk | Native tile NBT | Faces, paint, covers and fluid tanks are saved with each pipe's tile and nowhere else. |
| Dimension ownership | One `WorldPipeGraphs` per dimension | Pipes at one position in two dimensions stay in graphs of their own. |
| Exact item batches | Ingress-owned allowance accounting and the robotic-arm buffer | Rejected simulations must not spend live inventory, fairness or elapsed-time credit. Real transfers debit shared ingress accounting. |
| Virtual cover-admission packets | Transient `ItemStackHandler` subclass | Preserve the requested virtual packet count without changing real inventory stack limits. |
| Runtime cover modes | Forge/Cleanroom enum helpers and `TransferMode` | Refresh the owner-defined `VALUES` snapshot separately from JVM enum caches. Preserve saved ordinals; external references to an older array remain unchanged. |
| Pipe promotion to a ticking tile | Existing pipe-cover holder and promotion handoff | Retain live cover/filter/wrapper identity during promotion, and hand the pipe's place in its graph to the new tile. Generic copies remain detached and do not share covers. |
| In-flight transfers during promotion | Shared transient guard and successor forwarding | A transfer must release the same guard after promotion. Counter, budget and fairness access forwards to the replacement owner. |
| Fluid records | Native NBT codecs and validation | Preserve recoverable fluid records that cannot be assigned to the current channel layout. |

These responsibilities stay in the transport implementation. Presentation libraries do not own
route budgets, graph changes or saved pipe state. Additional helpers should have one clearly
defined owner and preserve what [Pipe networks](pipenet-compatibility.md) says a neighbour can
rely on.

The supported runtime and validation scope are recorded in
[release validation](pre-delivery-qualification.md). Optional addon behavior requires its own
compatibility checks; a successful loader start does not establish transfer or save correctness.
