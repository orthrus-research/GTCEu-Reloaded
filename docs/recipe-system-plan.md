# Recipe system plan

Status: proposed. Nothing on this page is implemented. The decisions it carries out are in the
[recipe system design](recipe-system.md); the order of work, the gates and the targets here are not yet
agreed. The page is revised for the decisions and for an inventory of the machines GTCEuR registers today:
each mechanic the decisions need and each machine class GTCEuR lacks has a phase, and so does the wear of
tools and parts, which acts outside recipes.

## What there is to build from

GTCEuR registers 84 families of single blocks (530 machines at the default configuration), 45 multiblock
controllers and 64 families of multiblock parts. 53 of its 56 recipe maps hold recipes, 21,634 at the default
configuration with high-tier content off, 266 of them the large chemical reactor's copies of the chemical
reactor's: 82% draw ULV or LV power and 2% IV or more, and recycling and forming make two thirds of them. A
recipe's EU/t is the least power it needs, not the tier at which its inputs become reachable.

Sorted into the unit operations of chemical, metallurgical and manufacturing engineering, those recipes and
machines cover 69 classes:

| Best performer | Classes | Examples |
| --- | --- | --- |
| A machine built for the operation | 38 | crushing, distillation, cracking, forming, assembly, fusion |
| General machines, alone or beside partial ones | 18 | the chemical reactor carries 11 classes; one electrolyzer stands for every cell |
| Partial performers only | 7 | screening in the sifter, molten-salt electrolysis |
| None | 6 | flotation, electrostatic separation, drying, adsorption, roasting, nuclear fission |

Of the decisions of the design, today's machines carry 5 as they are and 13 with changed logic. 8 need a
machine class GTCEuR lacks, and 18 need a mechanic its code lacks.

GTCEuR builds its own machine classes, as single blocks and multiblocks, for the operations it needs. The
machines of other packs, Supersymmetry's among them, show which operations a large pack found worth a machine
and how it built them. They are references for design, not machines GTCEuR has or depends on.

## How the work is ordered

Chemistry, forming, assembly, recycling, ore processing and fuels are one model, so no phase delivers one of
them alone. A phase delivers one layer for all of them:

- The first three phases build the model, with every condition and flow a process states, and run one chain
  of content through every layer, from an ore block to a recycled part and the fuel that powered it, on the
  first machine classes GTCEuR builds for itself. That chain is where the layers are proven to fit, before
  any of them is widened.
- The next six widen one layer each against that chain: rules, machine runtime, networks, client, machine
  classes, and the world's deposits and sources. Rules and runtime need only the chain. Networks, client and
  the world need the runtime, and machine classes need the rules and the runtime.
- The last two convert the content and open the system to addons.

The system in use keeps running beside the new one until phase 9, so every phase ends in a game that loads
and plays. Phase 9 removes it. No content, amount or convention is carried over.

A gate is a measurement. Where a gate names a figure from today, it is one of those in
[Cost at scale](recipe-system.md#cost-at-scale), taken again the same way on the phase's build.

| Phase | Layer | Needs | Can run beside |
| --- | --- | --- | --- |
| 0 | Quantities, report, digest | | |
| 1 | Substances, forms, conditions, transformations, proof | 0 | |
| 2 | One chain through every layer | 1 | |
| 3 | Families and policies | 2 | 4, 5, 6, 8 |
| 4 | Machine runtime: ledger, kept inventory, rate and scheduling | 2 | 3 |
| 5 | Networks, carriers and covers | 4 | 3, 6, 7, 8 |
| 6 | Client | 4 | 3, 5, 7, 8 |
| 7 | Machine classes | 3, 4 | 5, 6, 8 |
| 8 | World: deposits and sources | 4 | 3, 5, 6, 7 |
| 9 | Content and removal of the old system | 5, 6, 7, 8 | 10 |
| 10 | Extension | 7 | 9 |

## Where the mechanics and machine classes fall

The mechanics the decisions need, in the phase that builds each and the phase that widens it:

| Mechanic | Phase |
| --- | --- |
| Gibbs energies beside enthalpies, and a recipe that equilibrium forbids rejected at load | 1 |
| Wear of tools and parts as a kept inventory, by use or by running time, with a destination | 1, run in 4 |
| A product slate bounded by a cited table, with a declared law for a second severity | 1 |
| Surrogates of crude cuts with aromatic and C8 to C9 parts | 1 |
| Fuel properties with mixing rules: octane, cetane, sulfur and purity | 1, read by engines in 3 |
| A lean body's grade under the assay rule | 1, placed in 8 |
| The ledger keyed by substance and kept across a change of recipe | 2, widened in 4 |
| A kept inventory of rate times residence over 1,000, with wear | 2, widened in 4 |
| Recovery by the tier's heat exchanger, paid in capital | 2, the default of every hot class in 3 |
| A throughput limit by tier for each class without an energy floor | 3, applied in 4 |
| A sulfur dioxide allowance by generator class and tier | 3, its scrubber and sulfur recovery classes in 7 |
| Voiding at its disposal work and a carrier | 3, voiding modes and covers in 5 |
| A continuous machine at one rate between events | 4, on its network in 5 |
| A standing wall loss by size, paid running or idle | 4, a standing load in 5 |
| The energy contract an addon's container may declare | 5, documented in 10 |
| Deposits placed by the reach of their extractor's tier | 8 |
| Reach growing 2.52 times a tier | 8 |
| Biomass priced or rate-limited | 8 |
| The scarcity gate above IV | 8, the content it gates in 9 |

The machine classes GTCEuR builds, in order. Each takes over operations that a general machine carries
today or that nothing performs:

| Where | Classes | Takes over from | Why at this point |
| --- | --- | --- | --- |
| Phase 2, the chain | A plant home with a digester and a precipitator that keep their liquor; a kiln on a fired heater; a molten-salt cell with kept anodes | the chemical reactor, mixer, centrifuge, blast furnace and electrolyzer in the aluminium chain | the chain proves kept inventory, heat as a flow, the hottest member's floor and a cell |
| Phase 7, heat | A fired heater for every hot class; a roaster with its sulfur dioxide; a reduction furnace for ore with its gas, and a converter for steel; a by-product coke oven and a gasifier; steam homes for washing and reduction | the blast furnace's reductions; steel made from pure iron; the coke oven | a temperature class and a heat source are inputs to every later hot class; steel from ore is the commonest chain; the steam age smelts on fuel |
| Phase 7, ore | A grinding mill beside the crusher; flotation as a single block and a multiblock, with tailings by the assay rule; an electrostatic separator | the macerator; centrifuging impure dust; the electromagnetic separator for mineral sands | flotation at EV is the one tier still losing on the decided rules, and lean ore needs it |
| Phase 7, solutions and solids | Digester, precipitator and settler beyond the chain; thickener, filter, dryer and crystallizer | the centrifuge, chemical bath and autoclave | the platinum and rare-earth chains; throughput limits for steps without a floor |
| Phase 7, reactors and cells | Batch, stirred-tank, fixed-bed, fluidized-bed and loop reactors, each with its limit and kept catalyst; reformer, methanol and shift reactors; aqueous cells; a scrubber and a sulfur recovery unit | the chemical reactor and its large copy; the electrolyzer | distinct limits for each home; the sulfur allowance |
| Phase 7, gases and refining | An EV cold box beside air separation at HV; pressure-swing adsorption at lower tiers; vacuum distillation, catalytic reforming, isomerization, alkylation and hydrotreating; cracking classes | the vacuum freezer, the distillation tower and the cracker | pressure does not move a boiling point; refining's reward is fuel quality |
| Phase 7, power | Steam grades as substances; boilers rated by radiant wall; a slow engine from EV; combined cycle; a once-through reactor plant from EV | fixed tables of EU a millibucket; residue burned only in large boilers | generator efficiency by the age's approach; nuclear energy from EV |
| Phase 8, the world | A deep miner that draws a deposit as a declared source | miners that break blocks | a block-breaking miner at UV and 16 times its demand takes 47% of a server tick |

Left to decide or left out:

- Semiconductor fabrication is modelled as processes (deposition, etching, doping) or kept as assembly; not
  yet set. Either way purity grades and cleanroom levels get a role.
- Rolling, casting and the other forming stand-ins stay. Their classes are named so that limits by tier can
  be given a class.
- Generated decomposition of a compound into its elements (161 electrolyzer recipes today, hydrocarbons and
  alcohols among them) stays only where it is electrolysis, priced at its floor; a thermal split such as
  methane to carbon and hydrogen, which today undercuts reforming about 60 times, moves to a pyrolysis class
  or goes. Not yet set.
- Farming, food and textiles are not planned beyond the price or rate of biomass.

## Phase 0: quantities, report, digest

Builds what every later phase counts in. Nothing in the game changes.

- Whole-number quantity types for the mass quantum, a piece (`144,000,000 q`), a millibucket of liquid
  (`1,000,000 q`) and a millibucket of gas (one reaction unit), with overflow checked: a remainder in an
  `int`, totals in a `long`.
- Standard atomic weights in millidaltons for every element. `Elements` counts nucleons today and is off by
  a median of 0.4%.
- The load report: sources, sinks, wear, boundaries and policies, each with its owner and source location,
  including what acts outside recipes: a machine's state effects and destruction.
- A defined iteration order for everything derived at load, and the digest of the derived tables.

Gate: the digest is equal between two launches, and between a client and a dedicated server, of one
installation.

## Phase 1: substances, forms, conditions, transformations, proof

Builds the model of the design and the check over it. No machine runs it yet.

- Registries for elements, substances, mixtures, boundaries, forms and compositions, declared under a
  namespace by the core and by addons alike.
- Thermochemical data on a substance, enthalpies and Gibbs energies, with the provenance of each value.
- Mixtures by parts: a gas mixture under a mass bound of 2.84 units a part, a mixed cut as a liquid of
  declared state, and the surrogate of each crude cut with aromatic and C8 to C9 parts. A registered gas is
  its own substance.
- Properties with mixing rules on a substance: octane, cetane, sulfur and purity.
- The five kinds of transformation (reaction, forming, assembly, recovery, extraction) as data.
- Conditions a transformation states: a temperature class, a pressure and an atmosphere (inert, reducing or
  vacuum), and heat as a declared flow, released, required or recovered, at its temperature class.
- A destination for every output: wastes, a generator's exhaust computed from its fuel (carbon dioxide, water
  and sulfur dioxide) and its combustion air as a declared source.
- World sources as extractions with their conditions: stone from lava and water, air by dimension, water by
  biome, fish, crystals and time.
- The assay of an ore block, with the grade of a lean body.
- Wear: a tool's or part's kept inventory of its own substance, used up by use (a tool, per craft or block)
  or by running time (a turbine rotor, a catalyst), with its destination when it is used up.
- The proof: elements, charge and enthalpy balance over a transformation, equilibrium allows it, a product
  slate lies within its cited table, an error at the author's source location when one of them fails, and a
  list of what could not be proven because it touches a boundary.
- The Groovy declarations of the authoring sketch, for substances and for transformations.

Takes over from `Material` (components, formula, the flags that drive generation), `Elements`, the fractions
of `OrePrefix`, and the exact amounts the recycling ownership registry already keeps, which become
compositions.

Gate: every material with components today has a substance, with the count of those that do not reported. A
transformation with a seeded imbalance of each kind, one that equilibrium forbids, a slate outside its table
and an output with no destination are each rejected at their line. The time the proof adds to a load is
measured, and that figure is the budget later phases hold.

Decided first: the pinned table of atomic weights and thermochemical data, how natural mixtures get assays,
and how a lean block declares its quarter of the grade, as a quarter of the multiplier or as a declared
grade.

## Phase 2: one chain through every layer

Aluminium, as in the authoring sketch, on the new model only and in the thinnest form of each layer. Its
steps run on the first machine classes GTCEuR builds for itself, where today a chemical reactor, a blast
furnace and an electrolyzer stand in:

| Step | Layer it proves |
| --- | --- |
| A bauxite ore block with an assay, crushed, washed and separated, with tailings and byproducts | Extraction, mixtures, exact fractional yields |
| Alumina by digestion in sodium hydroxide and precipitation, in a plant that keeps its liquor | A plant home, a kept inventory, the floor of the hottest member |
| Alumina calcined in a kiln on a fired heater, recovering heat by the tier's exchanger | Heat as a flow, heat paid as heat, recovery |
| Aluminium in a molten-salt cell with kept anodes | Charge, enthalpy as EU, a cell class |
| Ingot to plate, rod, foil and bolt, by machine and by hand | Forming, a loss as a named policy, a tool's wear |
| A part assembled from them, and recycled | Composition, bounded recovery |
| Tailings and red mud carried away at their disposal work | A destination for every waste |
| A fuel burned in a generator that powers the chain, its exhaust a declared sink | Energy from enthalpy, efficiency by the age's approach |
| Each process bound to a machine class and stored as recipes through an owned group | Machine classes, binding helpers, typed definitions |
| The machines keep a ledger keyed by substance and are scheduled by events | Runtime |
| The machines are registered loads on their energy network, with their standing loss | Networks |
| A client computes their state, and their sound is bounded | Client |

Every later phase widens something that exists here end to end, so a layer that does not fit the others is
found while it is one machine class wide.

Gate: the chain plays on a dedicated server with a client. The load report holds nothing but its declared
exceptions. The plant is proven as one transformation and pays its hottest member's floor. Making a part,
recycling it and making it again returns no more matter or energy than went in, read from the ledgers and
from the wear of the tools and parts used, so a hand step's hammer, file and saw are counted. A
machine of the chain costs the server no more than one of today's, and a steady chain sends a watching
client nothing.

Decided first: what a machine class declares, and which properties of a transformation propose it; the
plant's own cost, a structure tier or a cost of its inventory's capacity; and what becomes of a ledger
remainder when a machine is broken.

## Phase 3: families and policies

Widens the rules to everything generated today.

- Families for forming, recycling and ore processing, which are 64% of the recipes of the measured pack, and
  for melting and solidifying, decomposition, alloying and fuels.
- The default policies: ore multipliers, byproduct tables, the deliberate losses (two plates from three
  ingots, gears at half yield, lens cutting, the halves lost to hand tools), tier bonus curves and recovery
  factors. Each has a name and bounds, and a pack can override or remove it.
- Recovery by the tier's heat exchanger as the default of every hot class: an NTU of 0.5 at MV doubling a
  tier to at most 19, counterflow in a multiblock or plant, parallel flow in a single block, paid in capital.
- Generator efficiency as the age's approach times the efficiency at maximum power, in place of fixed tables
  of EU a millibucket, and each engine class's acceptance of a fuel: a distillate engine refuses more than
  0.1% sulfur, no engine or turbine burns a fuel with dissolved gas, and diesel is the cut from 150 to
  360 °C.
- The sulfur dioxide allowance by generator class and tier; above it a sour fuel needs a scrubber or a
  sulfur recovery unit.
- The efficiency policy as a generator's only multiplier on a fuel's enthalpy: a turbine rotor's efficiency
  above 100%, the combustion engines' oxygen boost and the maintenance hatch's change of fuel duration are
  removed or held under it.
- A hand step's two declarations: its loss as a policy over the part's substance, and its tool's wear as a
  kept inventory of the tool's substance.
- Voiding at its disposal work, 10.4 EU a piece of tailings and 51.8 a piece of red mud, and a carrier.
- The class table: a throughput limit by tier for each class of steps without an energy floor, such as
  sulfur recovery, blending and degassing.
- The rule for a machine's capital, `4^0.65` times the tier below's, `4^0.85` for cells, which the machine
  recipes of phase 9 follow.
- The corrected amounts: a screw takes the bolt's 1/8, and a turbine blade's inputs equal its ten pieces.
- Binding helpers that propose a machine class, temperature, tier, duration and energy from substance data.

Takes over from the handlers in `gregtech.loaders.recipe.handlers` (`MaterialRecipeHandler`,
`PartsRecipeHandler`, `OreRecipeHandler`, `DecompositionRecipeHandler`, `RecyclingRecipeHandler`,
`WireRecipeHandler`, `WireCombiningHandler`, `PipeRecipeHandler`, `PolarizingRecipeHandler`,
`ToolRecipeHandler`), from `RecyclingRecipes` and from `FuelRecipes`.

Gate: for one set of materials, the recipes each family generates are counted against those the handlers
generate today, and every difference is one of the decided changes. Every generated recipe is proven or is
listed as touching a boundary. The load stays within the budget of phase 1.

## Phase 4: machine runtime

Widens the ledger, the kept inventory and event scheduling to every machine that runs a recipe.

- The ledger, keyed by substance and kept across a change of recipe, in simple machines, multiblocks, steam
  and primitive machines. A start runs as many reaction units as inputs, output space, voltage and rate
  allow, which replaces parallel logic.
- A kept inventory a process holds and does not consume, its rate times its residence time over 1,000, with
  wear: catalysts, electrolytes, seeds and liquors in place of inputs that are never consumed. A kept input
  grows with the rate, where today one is shared by a whole parallel batch.
- Wear by use and by running time for tools, turbine rotors and kept inventories, worked out from active time
  at each completion so that a machine no longer polled still wears.
- Maintenance kept as a named policy, replaced or removed, as decided; until then its problems accrue from
  active time at completion, as wear does.
- Exact fractions in place of chanced outputs, with a roll of the dice only where an author asks for one.
- A process bound by energy scales its rate with power at its authored energy a unit. The standard overclock
  is retired: a work step keeps its authored energy at every tier, its rate capped by ports and carriers. An
  operation has a minimum duration, with batches run in parallel above it.
- A continuous machine runs at a rate between events, and its outputs are batched off today's ticks.
- A hot machine loses heat through its walls by its size, paid running or idle; no machine runs below its
  full rate.
- The limits of each home: a batch hold-up for a single block, a heat-removal capacity for a multiblock, and
  the throughput limits of the class table.
- Every output has a port or a declared sink: trimming is declared by class, and a muffler emits its gas.
  Every tank and machine checks a gas mixture against its mass bound. Every stack handed between machines is
  at 25 °C, and the hot ingot keeps its rule.
- A queue of completion ticks. A machine with its power and its inputs is woken when its operation ends, and
  is otherwise not updated; a machine that needs a tick asks for one. Hatches and buses are woken by what
  changes in them. Machines that finish on the same tick all fire their events in that tick.
- Scheduled operations are saved with their machine, dropped when its chunk unloads and registered again
  when it loads. A world the game has stopped updating schedules nothing.
- The optional requirement to carry heat away, off by default.

Takes over from `AbstractRecipeLogic` and the logic classes built on it, from `OverclockingLogic`, the
per-tick walk of traits and covers in `MetaTileEntity`, the periodic structure check of
`MultiblockControllerBase`, the default use of `ChancedOutputLogic`, the maintenance accrual of
`MultiblockWithDisplayBase`, and the rotor damage of `MetaTileEntityRotorHolder`.

Before the tick path changes, the cause of the single ticks of 100 to 570 ms seen today is established, so
that a gain is not credited to the wrong change.

Gate, with targets derived from the measured cost of a start and a completion:

| Base | Today | Target |
| --- | --- | --- |
| 64,000 machines standing idle | as costly as running | under 1 ms a tick |
| 64,000 machines running 20-tick recipes | 32.7 ms a tick | under 10 ms |
| 18,000 vacuum freezers running | 50 ms a tick | under 10 ms |

Outputs over a long run equal the fractions exactly, a kept inventory wears at its declared rate, and a save
and reload in the middle of an operation loses nothing.

## Phase 5: networks, carriers and covers

Widens event scheduling to what connects machines. The electrical rules do not change: tiers, amperage, loss
per block of cable, transformers, diodes, and the explosion on too high a voltage.

- Energy: sources and running machines are registered on their network, which balances supply and demand
  when one of them changes and tells its loads when supply fails. A standing loss and a continuous machine
  are registered at their rate. Cable loss is a sink in the report. A network with sources at different
  losses, or fed by batteries, stays polled, as decided.
- An addon's energy container is polled unless it declares a contract, an accept rule with a draw schedule
  or a guaranteed supply.
- A chunk load walks the routes of its networks, and a transformer or diode saves and restores its buffer.
- Carriers grow four times a tier past today's caps, the conveyor's at LuV and the pipe's at IV. Hatches and
  kept-inventory vessels grow with the machine.
- Fluid pipes: a level between two events is a rate and a time. A pipe that carries nothing costs nothing.
  A gas is rated by mass, a mixture's mass bound is checked with containment, and a containment loss is a
  declared sink or the transfer is refused.
- Item pipes: routes are rebuilt when the network changes, not on a period, and are not sorted on the way.
- Conveyors, pumps and robot arms act on a change of inventory instead of every fifth tick.
- Covers: the ender fluid link and the infinite water cover are removed or priced, and voiding covers and
  voiding modes cost their disposal work.
- The Forge Energy boundary is declared in the load report, as a sink, and as a source where converters are
  enabled.

Takes over from `EnergyNet`, `EnergyNetHandler` and the push in `EnergyContainerHandler`, from
`TileEntityFluidPipeTickable`, from `ItemPipeNet` and `ItemNetHandler`, from `CoverConveyor`, `CoverPump`,
`CoverRoboticArm` and `CoverFluidRegulator`, and from `CoverEnderFluidLink` and `CoverInfiniteWater`.

Gate: on fixed layouts the energy delivered, the loss, and the cases that explode are those of today. Then,
against today's figures:

| Base | Today | Target |
| --- | --- | --- |
| 67,000 machines powered through cables | 50 ms a tick | the cost of the same machines fed directly |
| 256,000 fluid pipes carrying fluid | 50 ms a tick | cost follows changes of flow, not pipe count |
| Item insertion through 16 pipes | 2.8 µs | under 1 µs |

Decided first: for each of the two covers, removed or given a cost.

## Phase 6: client

Widens the four rules for what reaches a client.

- A machine's state is sent as a start tick and a duration, and the client computes progress and activity.
  What must still be sent is gathered into one packet a chunk a tick.
- A change of appearance is drawn without rebuilding a chunk section.
- A machine sounds only within hearing of a player, and the number of sounds has a bound.
- The client updates no machine that the server does not.
- Client and server compare the digest at login. Ledger remainders and temperatures go to open interfaces
  only.

Takes over from the update queue of `SyncedTileEntityBase`, from `MetaTileEntity.updateSound` and the tile
sounds of the sound manager, and from the part of the machine renderer that bakes a machine's state into its
chunk section.

Gate, with one player watching the whole base on the card and at the size measured today:

| Base | Today | Target |
| --- | --- | --- |
| 32,000 machines running, sounds on | 19 frames a second | the 1,010 measured with sounds off |
| 16,000 machines starting and stopping | 52 frames a second, 1,700 sections rebuilt a second | no section rebuilt by a change of state |
| 64,000 machines changing once a second | 66,000 socket writes a second | at most one a chunk a tick |

Decided first: what a digest mismatch at login does. Measured first: several players, and a client on
another computer.

## Phase 7: machine classes

Widens the machine classes of the chain to every operation that a general machine carries today or that
nothing performs. Each class is GTCEuR's own single block, multiblock or plant member, built on the class
declaration of phase 2 and the runtime of phase 4. It states its heat source and temperature class, its
pressure and atmosphere, its kept inventory and wear, ports sized from its declared flows and wastes, and the
limits of each home. A class takes over the general route it replaces in the same change: while furnace
smelting of ores, a generated decomposition or the cauldron wash still does the operation, the cheaper old
route is the one players use.

The classes come in the order of the table above:

1. Heat: a fired heater for every hot class, which burns fuel at furnace efficiency up to its temperature
   class; a roaster with its sulfur dioxide; a reduction furnace that consumes a reductant and gives its gas,
   for iron ore first, and a converter for steel, which take over the blast furnace's carbothermic and
   metallothermic reductions; a by-product coke oven that keeps gas, tar and ammonia, and a
   gasifier; steam homes for washing and reduction, and a fluid output on the steam extractor.
2. Ore: a grinding mill beside the crusher, its grind size read by flotation; flotation as a single block and
   a multiblock, its yield and tailings by the assay rule; an electrostatic separator for mineral sands.
3. Solutions and solids: digester, precipitator and settler beyond the chain, and thickener, filter, dryer
   and crystallizer, the classes without a floor at their throughput limits. The platinum and rare-earth
   chains move onto them.
4. Reactors and cells: batch, stirred-tank, fixed-bed, fluidized-bed and loop reactors, each with its limit
   and kept catalyst; reformer, methanol and shift reactors with a temperature, a pressure and their carbon
   dioxide; aqueous cells beside the chain's molten-salt cell; a scrubber and a sulfur recovery unit.
5. Gases and refining: the EV cold box, which splits ethylene, beside air separation at HV, and pressure-swing
   adsorption at lower tiers, both generated from a mixture's parts; vacuum distillation, catalytic
   reforming, isomerization, alkylation and hydrotreating; hydrocracking and steam cracking as cracking
   classes.
6. Power: steam grades as substances; boilers rated by their radiant wall; an engine unit capped in size
   inside an uncapped multiblock; the slow engine, which burns residue from EV; a combined-cycle multiblock;
   the once-through reactor plant from EV, 16 A with a 5% house load and three times the capital.

Gate: every operation class with no performer or only a general machine today has a class of its own or is
listed, with its reason, as left out. The chains moved onto the new classes prove. Scored on the factory
model with the classes' declared limits, the decided rules leave no tier losing; without them flotation at EV
loses.

Decided first: the minimum tier of each class, by gate material or by conditions as the design proposes,
and whether semiconductor fabrication is modelled as processes or kept as assembly.

## Phase 8: world: deposits and sources

Widens extraction from today's ore veins and bedrock fluid veins to the deposits and sources the design
declares.

- World generation places deposits by reach: a deposit is sized by the reach of its extractor's tier, which
  grows 2.52 times a tier (`4^(2/3)`), below y = 0 as well. A lean body holds a quarter of the grade in 5.66
  times the blocks of a rich one.
- Above a tier not yet set, a deep miner draws a deposit as a declared source, without breaking blocks or
  causing block updates.
- Uranium rock of 0.17% is placed only with water.
- Every world source checks its condition wherever it runs, a processing array included.
- Biomass is priced or rate-limited, by a growth rate or a price on its sources.
- The scarcity gate above IV: platinum metals at 5 g/t gate LuV, and by-product metals gate the tiers above.

Takes over from the ore vein and bedrock fluid vein generators and from `MinerLogic` above the deep miner's
tier.

Gate: at UV and its nominal demand about 2.7 deposits are opened an hour. A deep miner at 16 times the
demand of UV costs no block updates, against 47% of a server tick for miners that break blocks at an assumed
20 µs a block. Every world source appears in the load report with its condition.

Decided first: the tier from which the deep miner replaces breaking blocks, and how scarcity enters a
machine's cost. The one form tried, gate material priced at its energy a piece, makes LuV and ZPM lose.

## Phase 9: content and removal of the old system

Converts everything the mod ships and removes what the new system replaces.

- Every material becomes a substance with its data, and every hand-written recipe a transformation: the
  loaders in `gregtech.loaders.recipe` and its `chemistry` package.
- Recipes that a general machine stood in for move to their classes: the bauxite, platinum, rare-earth,
  steel and refinery chains first.
- Invented elements and the materials built on them are removed. 1,559 recipes name them today, 88 of them
  at LuV or above, and the content of LuV to UV is replaced under the scarcity gate.
- Machine recipes follow the capital rule of phase 3, by tier and home.
- Removed: the handlers named in phase 3, the convention of 1,000 mB to a formula unit with a dust count
  equal to the atom count, chances as the default for byproducts, and the paths of phases 4 to 6 that the new
  ones took over from.
- A guide for pack authors to what a pack rewrites.

Gate: the load report of the shipped content holds no unproven transformation outside its declared
boundaries. No chain in the whole graph of recipes returns more matter or energy than it took. The
[validation](pre-delivery-qualification.md) of a release is run again in full.

## Phase 10: extension

Opens to addons what the core used.

- The declarations for elements, substances, forms, machine classes, families, policies and checks are
  documented and held stable. An addon's machine class carries the same conservation, energy floor, limits
  and ports as the core's.
- The energy contract of an addon's container is documented. Whether GregTech's own multiblock hatches use
  the same contract is not yet set.
- Substance data stays rich enough for reactions to be proposed from it later. Proposing them is not built.

Gate: an addon outside the tree adds a form, a family, a policy and a machine class without a change to the
core, and its sources, sinks and boundaries appear in the same load report.

## What the plan leaves out

- Proposing reactions from element-level data.
- Fluids or items that carry a composition or a temperature.
- Compatibility with earlier content, in saves or in scripts.
- The machines of other packs. A pack's machines are references for GTCEuR's design; a pack that keeps its
  own declares them as machine classes through phase 10.
