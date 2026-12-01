# Recipe system design

Status: design in progress. Nothing on this page is implemented. The recipe API in use is described in
[typed definitions](typed-definitions.md), [recipe modifiers](recipe-modifiers.md) and
[recipe conditions](recipe-conditions.md). Sections marked *proposed* are open; the rest is decided. The
order of the work is in the [recipe system plan](recipe-system-plan.md).

## Purpose

Recipes for every material, fluid and item are derived from rules over substances instead of being written
one by one. A recipe that creates or destroys matter, charge or energy is rejected unless the difference is
declared by name, and so is anything outside recipes that does: the wear of tools and parts, and a machine's
state. The system is a core subsystem: packs and addons author against it in Java or Groovy, and extend it
through the same declarations the core uses.

Two goals of play shape its numbers. Tiering up drives the game: at every tier a factory has scaling to
solve on every front, in power, throughput, heat and logistics. And no single route is the best one
everywhere, so that a factory is a choice and not a solved problem.

## Decisions

- Conservation of elements, charge and energy is mandatory. Every exception is a declared source, sink,
  boundary or policy.
- Quantities are mass based, and kept exact by a ledger in each machine. The ledger is keyed by substance
  and kept across a change of recipe, so nothing is lost when a machine changes recipe and yields do not
  depend on the order of inputs.
- Machines and energy networks are scheduled by events instead of being polled every tick, except the energy
  networks and addon containers kept polled below.
- An energy network keeps today's choice, made every tick, of which source serves which load and at what
  voltage, so a network with sources at different losses stays polled: it is exact and takes no more steps
  than today. A store may still feed its own input through its network, and a battery buffer keeps today's
  split of charge in whole units with a signed remainder, so a network fed by batteries stays polled too. A
  push that sets off a blast still continues through the removed cables.
- A chunk load walks the routes of its networks, so machines in a chunk just loaded get power at once. A
  transformer or diode saves and restores its buffer, so no energy is lost on load. Machines that finish on
  the same tick all fire their events in that tick, which is exact and gives burst ticks of about 50 to 61
  ms for 64,000 machines in step.
- An addon's energy container is polled unless it declares a contract, an accept rule with a draw schedule
  or a guaranteed supply, which makes it event driven. Whether GregTech's own multiblock hatches use the
  same contract is not yet set.
- A requirement to carry away the heat a process releases is optional, off by default, and offered through
  the API.
- Chemistry, physical forming (milling, extruding, bending, grinding), assembly, recycling, ore processing
  and fuels share one model and are designed together.
- GregTech-style multipliers and modifiers stay, except the standard overclock, as named default policies a
  pack can override or remove. They are the reward for upgrading and may be applied to systems that lack
  them. Today's deliberate losses are policies of the same kind.
- Authors bind a transformation to a machine, tier, duration and energy. Helpers propose defaults.
- One millibucket of a liquid weighs ten grams and one EU is one kilojoule, so that fuel stays in proportion
  to the material it processes and present-day industry sits at HV to IV. Numbers that move under this scale
  are re-balanced, not kept.
- A gas is measured by amount: one millibucket of a gas is one reaction unit, with a definite mass that
  follows from its formula. Gases combine in whole-number ratios. Pipes and tanks are rated by mass for a
  gas as for a liquid, not by pressure class. A generator owns its combustion air as a declared source and
  its exhaust as a declared sink, unless a pack pipes them.
- A gas mixture may leave a machine, and is counted as a mixture by parts everywhere, under a mass bound of
  2.84 units a part and with tank checks in every machine. A registered gas is counted as its own substance,
  not as a mixture. A mixed gas cut may leave a plant as a liquid of declared state, counted by mass, as a
  C4 cut does.
- Only the elements of the periodic table exist. Invented elements, and the materials built on them, are not
  implemented.
- The machine class of a process is proposed from the physics of its transformation; which properties it is
  read from is open. A continuous machine runs at a rate between events instead of as a series of short
  operations, on the energy network as well: it makes fewer events, and its outputs are batched off today's
  ticks, which automation can observe.
- Each class of steps without an energy floor, such as sulfur recovery, blending and degassing, has a
  throughput limit by tier, given in the class table. The single-block and multiblock homes of a process
  have distinct limits, such as a batch hold-up for an autoclave and a heat-removal capacity for a loop
  reactor, so that each wins somewhere.
- An operation has a minimum duration. A machine whose rate would make its operations shorter, as rate
  following power does from LuV (0.1 to 2 ms an operation), runs batches in parallel to keep its rate, so
  that operations stay readable.
- A process may hold a declared inventory that it does not consume, such as an electrolyte, a seed or a
  circulating liquor. The inventory held is its rate times its residence time over a time scale of 1,000: a
  catalyst charge is 2 to 358 pieces from LV to IV, and 13.6 pieces wear out an hour at IV. A plant runs a
  net reaction with such an inventory kept inside, and is proven as one transformation. Tools and wearing
  parts are kept inventories of the same kind: a tool wears by use, a turbine rotor or a catalyst by running
  time, and each declares where its matter goes when it is used up.
- A plant pays the energy floor of its hottest member, since heat released at 70 °C cannot pay for digestion
  at 245 °C: the Bayer plant then takes 3,935 EU a piece of washed bauxite at HV against 3,955 for its steps
  apart, and still wins from EV. A plant has a cost of its own, a structure tier or a cost of its
  inventory's capacity; which of the two is not yet set. Every stack handed between machines is at 25 °C, so
  a plant is the only home of heat integration: six passes through a still cost 2.10 times what a tower
  does.
- An ore block holds a declared assay with the same amount of mineral for every ore, scaled by the ore's
  multiplier. The mineral of an ore that is a rock is a declared grade, a mixture by parts. Byproducts total
  at most one piece a block times the multiplier, and their yields are exact fractions instead of chances.
- World generation places deposits by reach: a deposit is sized by the reach of its extractor's tier, which
  grows 2.52 times a tier (`4^(2/3)`), so that about 2.7 deposits are opened an hour at UV at its nominal
  demand. A lean body holds a quarter of the grade in `4^1.25` times the blocks of a rich one, 5.66 times;
  how a lean block declares its quarter of the grade under the assay rule, as a quarter of the multiplier or
  as a declared grade, is not yet set. On the rules as decided lean ore takes 8% of wins; in the study's
  recommended set it takes 6%, and from IV at four times the nominal demand it costs within 1.27 times what
  rich ore does.
- Above a tier not yet set, a deep miner draws a deposit as a declared source, without breaking blocks or
  causing block updates. Miners that break blocks would mine 1,170 blocks a tick at UV at 16 times its
  demand, 47% of a server tick at an assumed 20 µs a block.
- Above IV a tier is gated by scarcity: platinum metals at 5 g/t, 34,000,000 EU a piece, gate LuV, and
  by-product metals gate the tiers above. How the scarcity enters a machine's cost is not yet set.
- Carriers grow four times a tier past today's caps, the conveyor's at LuV and the pipe's at IV, so that
  conveyors and pipes keep pace with power. Hatches and kept-inventory vessels grow with the machine.
- A cover that makes an axis free is removed or given a cost: the ender fluid link, which moves 8,000 mB a
  tick over any distance, and the infinite water cover. Which of the two each gets is not yet set.
- The energy floor of a process is its reaction enthalpy, its latent heats, and the heat to reach its
  temperature less a recovery, a named policy of the machine class whose default is the tier's heat
  exchanger. The exchanger's number of transfer units (NTU) is 0.5 at MV and doubles each tier, at most 19: a
  multiblock or plant recovers 0.33 at MV up to 0.95 at UV in counterflow, and a single block at most 0.5 in
  parallel flow. It is paid in capital, 10% of the machine a unit of NTU.
- Heat to temperature may be paid as heat: a fired heater class burns fuel at furnace efficiency up to its
  temperature class. A refinery then burns about 6.1% of its crude at every tier, and the steam age smelts
  on fuel.
- A process bound by energy scales its rate with power at the authored energy a unit. The standard overclock
  is retired: a work step, one without an enthalpy, keeps its authored energy at every tier, its rate capped
  by ports and carriers. A hot machine also loses heat through its walls, less a unit of capacity the larger
  it is; the loss is paid running or idle, and no machine runs below its full rate.
- Capital a unit of capacity falls as a machine grows. A machine's capital is a fixed recipe for its tier
  and home, `4^0.65` times the tier below's (2.46), or `4^0.85` times for cells (3.25), so one process
  machine of a tier costs 0.62 of four of the tier below.
- A generator's efficiency is `approach × (1 − √(Tc/Th))`, its age's approach times the efficiency at
  maximum power, at most 0.9 of Carnot, at the hot temperature its tier's alloy allows. Boilers are rated by
  their radiant wall, and an engine unit is capped in size inside a multiblock that is not. The steam age
  makes 1,919 EU from a coal.
- Nuclear energy is once-through from EV, and breeding stays closed. Uranium rock of 0.17% is placed only
  with water, and a reactor is a plant of 16 A with a 5% house load and three times the capital. Nuclear
  then gives 13% of power and uranium 18% of fuel.
- Refining's reward is fuel quality read by engines: octane, cetane, sulfur and purity, with mixing rules,
  decide which engine burns a fuel and how well, at a property and a mixing rule a substance. A distillate
  engine refuses more than 0.1% sulfur, no engine or turbine burns a fuel with dissolved gas, diesel is the
  cut boiling from 150 to 360 °C, and a slow engine, which accepts sour fuel, burns residue from EV.
  Hydrotreating then gives 68% more power a bucket at MV, and residue moves from the boiler to the engine
  at EV.
- Sulfur dioxide is vented free up to an allowance by generator class and tier; above it a sour fuel needs a
  scrubber or a sulfur recovery unit. Capture of carbon dioxide, a game rule that would price it at the
  energy of capture, is off. Voiding costs its disposal work, 10.4 EU a piece of tailings and 51.8 a piece
  of red mud, and a carrier to take it, so every solid has a destination.
- Natural mixtures without a composition are allowed as declared boundaries.
- The surrogate of each crude cut has aromatic and C8 to C9 parts, for real hydrotreating hydrogen and
  heating values within a percent. The substance table carries Gibbs energies beside enthalpies, and a
  recipe that equilibrium forbids is rejected at load.
- A product slate is bounded by a cited table, within a tolerance (0.5 point on the crude oil chain), with a
  declared law for a second severity. Pressure does not move a boiling point in a separation, so ethylene
  needs the EV cold box and ethanol serves MV and HV.
- Biomass is priced or rate-limited, so the ethanol route to polyethylene (6,571 EU a piece at MV) and the
  cracker (25,982 at EV, with its co-products) each have a place.
- No compatibility with earlier content, amounts or conventions is kept.
- Authors write transformations and families of transformations. Proposing reactions from element-level
  data is not built now; the substance data is kept rich enough to allow it later.
- Every rule, a family as much as a single reaction, expands to stored recipes at load. A recipe is resolved
  at lookup only in maps whose inputs cannot be listed.
- A client is told what it can compute a machine's state from, and what must still be sent is gathered by
  chunk and tick. A change of appearance rebuilds no chunk section, sound is bounded by what a player can
  hear, and the client polls no machine the server does not.

## What it replaces

- A recipe map stores recipes in a trie keyed by the distinct input ingredients, items before fluids,
  without amounts. A second recipe with the same input set is rejected; integrated circuits exist to tell
  such recipes apart.
- Registration checks structure only: inputs present, outputs present unless the map allows none, slot
  counts, nonzero EU/t, positive duration.
- Three unit conventions are kept by hand: pieces as fractions of `GTValues.M`, 144 mB of molten material
  per piece, and 1,000 mB of a chemical fluid per formula unit with a compound's dust count equal to its
  atom count.
- A material's components feed its displayed formula, the decomposition generator and recycling. Recipe
  quantities never consult them, so every recipe restates the chemistry by hand.
- Nothing checks that a recipe conserves anything.
- Matter and energy also move outside recipes. Tools lose durability in crafting and mining, turbine rotors
  wear while they run, maintenance problems lengthen operations, and a generator's rotor, oxygen boost or
  maintenance hatch raises the EU a fuel gives. No tool or turbine rotor can be recycled, so a broken one
  leaves nothing.

A static screening of the scripts of Supersymmetry 0.2.0.1-patch2, the most thorough hand-written chemistry
available, shows what conventions alone achieve. It reads literal recipes only and is approximate. Of 1,876
recipes whose every ingredient has a declared composition, 897 balance exactly against those compositions;
2,208 more involve an ingredient with no composition. A disagreement shows that a declaration and a recipe
differ, not which of them is wrong, and that is the cost of keeping the two as separate facts.

## Model

| Term | Meaning |
| --- | --- |
| Element | An identity with a standard atomic weight. Isotopes that matter are elements of their own. |
| Substance | A species with a formula, a charge and thermochemical data; or a mixture declared as parts of other substances; or a boundary with no composition. |
| Form | A shape a substance takes as an item (dust, ingot, plate, rod), each a fixed fraction of one piece; or a fluid. |
| Composition | The mass of each substance in an item, for items made of several. |
| Transformation | A rule that turns quantities of substances, forms or items into others. |
| Process | A transformation bound to a machine class, conditions, tier, duration and energy. |
| Family | A transformation written once over every substance or form that matches, such as plate from ingot. |

A transformation is one of these kinds, all checked by the same arithmetic:

- **Reaction:** substances with stoichiometric coefficients. Element counts and charge balance exactly.
- **Forming:** forms of one substance. The mass of the substance is unchanged; a loss is a declared sink.
- **Assembly:** items from items. The output's composition is the sum of what was consumed; with several
  routes it is the minimum per substance, so no route can be recycled for more than the cheapest one cost.
- **Recovery:** an item back to substances, never more than its composition times a declared recovery
  policy.
- **Extraction:** matter entering from the world (ore, air, fluids in the ground). Always a declared source.

Wear is not a transformation: a tool or part loses its own substance while it shapes or carries another, an
iron hammer forming aluminium. It is the kept inventory of the tool or machine (see [Decisions](#decisions)),
used up by use or by running time at a declared rate, with a declared destination when it is used up.

## Forms and conversions today

Read from the material generators and measured on the recipes a running pack holds (see
[Measurements](#measurements)):

- One piece (a dust, ingot, gem or plate) is the unit. Other forms are fractions of it with the denominators
  2, 4, 8 and 9, or multiples up to 12. Nine materials have a block of 4 or 1 pieces instead of 9, and two
  have a rod of 4 or 5.
- One piece of a material's own fluid is 144 mB in 872 of the 873 conversions between an item and its fluid
  that mod code registers.
- Of 13,232 machine conversions between forms registered by mod code, about 96% keep the amount of material
  exactly.
- The rest are few and of two kinds. Deliberate losses: the forge hammer makes 2 plates from 3 ingots, the
  alloy smelter makes gears at half yield, cutting a lens from an exquisite gem loses about a third, and the
  autoclave grows a gem 70% of the time. Mismatched amounts: a screw is 1/9 of a piece and a bolt 1/8 while
  each converts to the other one for one, and a turbine blade of 10 pieces is pressed from 10 2/9.
- By hand almost every step loses half: 2 ingots give a plate, an ingot gives one rod, a plate gives 2 foils
  or one wire, a rod gives 2 bolts or one ring. Machines do the same steps without loss, so better tools
  recovering a loss is already the rule.
- A hand step also wears its tool. A hammer loses 2 of its durability a craft, a file and a wire cutter 4,
  and an iron tool lasts 256, so each craft spends 0.016 to 0.064 of an ingot of the tool's metal: 4.7 to 51%
  of the metal of the part it makes, beside the half lost. Repair takes ingots or plates of the tool's own
  metal.
- Chemistry keeps a second convention beside this one: 1,000 mB per formula unit and a dust count equal to
  the atom count.

In the new model each deliberate loss is a named default policy that a pack can override or remove. A hand
step declares two things: its loss, a policy over the part's substance, and its tool's wear, a kept
inventory of the tool's substance, since a policy over one substance cannot express the wear of another. The
mismatched amounts are corrected: a screw takes the bolt's 1/8, and a turbine blade's inputs equal its 10
pieces. The second convention goes away.

## Mass at every scale

Every quantity is a whole number of one mass quantum, written `q`.

| Scale | Quantity | Rule |
| --- | --- | --- |
| Element `e` | `A(e)` | Standard atomic weight in millidaltons, a whole number. |
| Substance `s` | `M(s)` | `M(s) = Σ n(s,e) · A(e)` over the formula. |
| Mixture | `M` | Declared by parts `p(i)` of substances: `M = Σ p(i) · M(i)`; the mass share of part `i` is `p(i) · M(i) / M`. |
| Reaction unit | mass moved | One unit of a reaction with coefficients `ν(i)` moves `ν(i) · M(i)` quanta of substance `i`. |
| Liquid | 1 mB | One millibucket of any liquid has mass `1,000,000 q`. |
| Gas | 1 mB | One millibucket of a gas is one reaction unit, with mass `M(s)` quanta. |
| Piece | `U` | One dust, ingot or gem of any substance has the mass of 144 mB: `U = 144,000,000 q`. |
| Form `f` | `φ(f) · U` | Today's fractions: plate 1, rod 1/2, foil 1/4, bolt 1/8, nugget 1/9, block 9. |
| Composite item | sum | The masses in its composition. |
| Ore block | assay | Two pieces of mineral, or of a declared grade, times the ore's multiplier, plus byproduct minerals and host rock. See [Ore](#ore). |
| Stack, tank, pipe | count × mass | Pipe and machine rates are quanta per tick, for a gas as for a liquid. |
| Energy | per reaction unit | See [Energy](#energy). |

A piece is 144 mB because the forms need it. Their denominators are 2, 4, 8 and 9, so only a multiple of
72 mB keeps every form a whole number of millibuckets, and 144 is the ratio in use. At 1,000 mB a nugget
would melt to 111.11 mB. Mass balance needs no separate check: mass is a linear function of the element
counts, so a reaction that balances its elements balances its mass. The player-facing rule is that the
masses on both sides of a recipe add up to the same number.

One millibucket of a liquid weighs ten grams. A bucket is then a ten-liter bucket, an ingot 1.44 kg, a
nugget 160 g and a block of nine about 13 kg. `q` is ten micrograms and one reaction unit is ten millimoles.

A gas is counted by amount, because gases combine by amount: two millibuckets of hydrogen and one of oxygen
make two of steam. One millibucket of a gas is one reaction unit, ten millimoles. Its mass is its formula
mass in quanta, 20 mg for hydrogen and 320 mg for oxygen, so mass stays exact. A millibucket of water then
boils to 55.5 millibuckets of steam, where the figure today is 160.

The size is kept at one unit because of mass: above 2.84 units, a millibucket of the heaviest gas would
outweigh a millibucket of liquid. Gas flows are large in return. An LV gas turbine of 33% efficiency on
three times the air it needs burns 12.1 mB of methane and 345 mB of air a tick, and a tank of methane holds
53 times less energy than one of diesel. Pipes and tanks are therefore rated by mass for a gas as for a
liquid, a generator's air and exhaust are its own declared source and sink unless a pack pipes them, and
interfaces show a gas in a larger unit.

A liquid mixture is counted by mass and consumed in whole multiples of its formula mass. A gas mixture is
counted by amount and consumed in whole multiples of its parts, so a machine never consumes a fraction of a
quantum of any substance.

The ten-gram label changes no number in a recipe, but it is not free. Enthalpy ties energy to mass, so the label
fixes what one EU and one voltage tier are in real units, and two things must stay in proportion. The energy
in a quantity of fuel must make sense against the material it processes, in machines about a block in size
that work in seconds. And the tiers stand for ages, with present-day industry at HV to IV.

| Tier | EU/t | 1 mB as 1 g, 1 EU as 100 J | 1 mB as 10 g, 1 EU as 1 kJ | 1 mB as 1 kg, 1 EU as 100 kJ |
| --- | --- | --- | --- | --- |
| LV | 32 | 64 kW | 640 kW | 64 MW |
| HV | 512 | 1 MW | 10 MW | 1 GW |
| IV | 8,192 | 16 MW | 164 MW | 16 GW |
| UV | 524,288 | 1 GW | 10 GW | 1 TW |

A large industrial machine today draws on the order of 10 MW, the largest furnaces a few hundred megawatts
and the largest generators one to two gigawatts. Ten grams puts the first at HV and the others at IV, as
multiblocks on several amperes. One gram would put the present at EV to UV, and one kilogram would make an
LV machine a power station.

Blocks and placed fluids are not literal volumes. A block of nine ingots is a stack of them, and a placed
bucket still fills a block.

Density stays a described property of a substance. It does not set the mass of a piece: a block of any
metal is nine pieces.

### Why exactness cannot live in whole pieces

A reaction's masses can be scaled until every side is a whole number of pieces. How large that batch gets
was measured on the 897 exactly balanced recipes above, with every piece and millibucket carrying one unit
of mass. A piece of 144 mB only makes these batches larger:

| Atomic weights rounded to | Largest solid count, median | 90th percentile | Recipes with every solid at most 64 |
| --- | --- | --- | --- |
| 1 Da | 59 | 245 | 52% |
| 0.5 Da | 86 | 443 | 41% |
| 0.1 Da | 443 | 2,479 | 20% |
| 0.01 Da | 7,455 | 26,885 | 8% |

The same recipes today have a median largest solid count of 5. At 1 Da the numbers are readable (40 oxygen
and 31 phosphorus give 71 phosphorus pentoxide; 26 aluminium hydroxide give 17 alumina and 9 steam), but
half the recipes need more than a stack of one ingredient and atomic weights are off by up to several
percent. At real atomic weights whole-piece batches are out of reach.

### Ledger

Exactness lives in the machine instead. Each machine keeps, for every substance it has in flight, a
remainder in quanta smaller than one piece or one millibucket.

- Inputs enter as whole pieces and millibuckets. The reaction advances in whole reaction units. An output
  leaves as a whole piece or millibucket once its remainder reaches one.
- Whole inputs wait in the machine's slots and tanks and are debited when a unit runs, so the ledger never
  holds a whole piece or millibucket of anything.
- All arithmetic is on whole numbers; a remainder fits an `int`, totals use `long`.
- A recipe shows the masses of a nominal batch. A start runs as many reaction units as the inputs, the
  output space, the voltage and the machine's rate allow, which is what parallel logic computes today.
- Automation that expects fixed outputs declares them rounded down. The ledger never returns less, and the
  surplus leaves as an occasional extra piece. *(proposed)* The declared output is what one start from an
  empty ledger emits. It is generated, never written by hand. A nominal batch is sized so that each main
  solid output reaches at least one piece; a byproduct below one piece is declared as none and leaves
  through the ledger.
- A remainder left in a machine that is broken is a sink, or drops as residue. A change of recipe keeps it,
  since the ledger is keyed by substance.
- The ledger is read and written when an operation starts and when it completes, where parallel logic and
  output insertion already run. It adds nothing to a tick.

## Ore

No ore-stage form has a declared amount today: not the ore block, nor crushed, washed or centrifuged ore, nor
impure or pure dust. The recipes are the only statement of what an ore block holds. For an ore of multiplier
1 on base-tier machines:

| From | Machine | Gives |
| --- | --- | --- |
| Ore block | Furnace | 1 ingot |
| Ore block | Forge hammer | 1 crushed ore |
| Ore block | Macerator | 2 crushed ore, and the first byproduct at 14% |
| Crushed ore | Ore washer | Washed ore, the first byproduct at 33.33%, 1 stone dust |
| Washed ore | Thermal centrifuge | Centrifuged ore, the second byproduct at 33.33% |
| Centrifuged ore | Macerator | 1 dust, and the third byproduct at 14% |
| Crushed or washed ore | Macerator, then centrifuge | Impure or pure dust, then 1 dust, with byproducts at 14% and 11.11% |

Direct smelting gives one ingot. The full chain gives 2 dust of the mineral, about 1.75 dust of byproducts
and 2 stone dust. The 14% chances grow by 8.5% a machine tier. Of 109 ores, 71 have multiplier 1 and the
rest 2 to 6.

In the new model:

- An ore block has a declared assay: the mass of its mineral, of each byproduct mineral and of host rock. It
  is the declared source of everything the chain yields, sized for what the best machines recover.
- The assay holds the same amount of mineral for every ore: two pieces times the ore's multiplier, which
  stays the tuning knob. The metal a block yields then follows the mineral's chemistry, so two ores of one
  metal differ. Magnetite is about 72% iron by mass and pyrite about 47%.
- The mineral of an ore that is a rock, as bauxite is, is a declared grade: a mixture by parts, counted in
  pieces like a mineral. Its gangue leaves where chemistry releases it, at the digester and not at the
  crusher, and an ore family skips the stages that remove nothing from it. Two pieces of a bauxite grade
  hold 0.54 ingot of aluminium, so such an ore's multiplier is tuned again.
- Byproducts total at most one piece a block times the multiplier, split by declared shares, and each names
  the step that releases it. Each crushed ore carries one piece of host rock. A trace is an assay line of
  its own in whole quanta, sized by policy and named as such: gallium at 50 ppm of the ore would be one tiny
  dust in 1,111 blocks.
- Each stage form is the block's mixture less what earlier steps removed. Its weight is computed and differs
  between ores.
- Each step is a separation that conserves mass. What it does not recover leaves as tailings: stone dust as
  an item by default, as the ore washer gives today, with voiding, at its disposal work, as an option.
- Routes differ in recovery, not in creation. Direct smelting, where a furnace reaction exists, recovers
  half the mineral and nothing else.
  Longer routes and higher tiers recover more, up to the assay.
- A byproduct yield is an exact fraction through the ledger, where it is a chance today. A yield of 1/9 is
  one tiny dust's worth an operation and a whole dust every nine. A machine's tier raises the fraction as it
  raises the chance today. Dust, small dust and tiny dust remain the denominations: 1.44 kg, 360 g and 160 g.
- Other chanced outputs, such as gem sifting, become exact fractions the same way. A chance stays a roll of
  the dice only where an author asks for one.

## Declared exceptions

- **Source:** matter enters. Ore yield, air collection, drops, a catch a machine makes from nothing,
  creative items.
- **Sink:** matter leaves. Voiding, process loss, residue, incomplete recovery.
- **Wear:** a kept inventory used up by use or by running time: a tool's durability, a turbine rotor, a
  catalyst's slow loss. Each declares its rate and where its matter goes when it is used up.
- **Boundary:** a substance with no composition. A transformation that touches one cannot be proven and is
  reported as unproven.
- **Policy:** a named, bounded set of parameters with defaults: ore yield multipliers, byproduct tables,
  recovery factors, tier bonus curves, chance boosts.

Every one of these is listed in a load report with its owner and source location. Balanced transformations
compose: any chain of them is balanced. The report is the whole audit surface for conservation only because
what acts outside recipes is declared in it too: wear; a machine's state, such as maintenance problems, a
generator's multipliers, a turbine's spin-up and stored heat that drains; and destruction, such as an
overvoltage explosion, a burnt cable and a pipe that voids what it cannot hold. Each is a source, sink, wear
or policy like any other, or it is removed.

Steps that change a recipe when a machine starts are part of the proof, maintenance and recipe modifiers
among them. Output trimming to a machine's slot limits is a sink. A tier chance boost is a policy bounded by
the stoichiometric amount. Parallel operation scales reaction units and stays exact. Overclocking changes
time and energy only. *(proposed)* Bonuses for better machines recover a declared loss and approach full
yield; they never exceed it, and matter enters only through sources.

## Energy

Each substance carries a standard enthalpy of formation. A reaction unit's enthalpy change is the
difference between products and reactants, and one constant converts it to EU.

- A process that absorbs energy draws at least that much EU or heat.
- A generator or a heat recovery releases at most what the reaction gives, times a declared efficiency.
- Any cycle of processes therefore returns no more energy than it took.
- A substance without thermochemical data is a boundary for this check and is reported.
- Melting and boiling points and latent heats are substance data. Helpers use them to propose a machine
  class, temperature and tier.
- Charged species carry a whole-number charge and electrons appear as a species in half-reactions, so
  electrolysis can be bound to the charge it moves.

### Electrical parts

The electrical rules stay as they are: voltage tiers, amperage, loss per block of cable, transformers,
diodes, and the explosion of a machine that receives a voltage above its input voltage. These parts move or
store EU and can only lose it. Cable loss and a substation's passive drain are sinks.

Enthalpy enters where EU is converted:

- **Generators:** output is at most the fuel's reaction enthalpy times an efficiency policy by tier, the
  age's approach times the efficiency at maximum power (see [Decisions](#decisions)). Fuel values are derived
  from the fuel and its products; nobody writes a burn value. Combustion air is the generator's declared
  source and its exhaust a declared sink, unless a pack pipes them. The efficiency policy is the only
  multiplier on a fuel's enthalpy, so today's others are removed or held under it: a turbine rotor's
  efficiency above 100%, the combustion engines' oxygen boost (1.5 and 2 times the EU a millibucket) and the
  maintenance hatch's change of fuel duration (up to 11% more EU a millibucket). A turbine rotor that stays is
  the generator's wear.
- **Heat to temperature:** the floor of a process is its reaction enthalpy, the latent heat of any phase
  change, and the heat to bring what it processes to its temperature, less a recovery. The recovery is a
  named, bounded policy of the machine class, by default the tier's heat exchanger. The heat a substance
  needs to reach a declared temperature is substance data. The rule holds for every process class, not for
  furnaces alone: that heat is 1.4 times the reaction's enthalpy when alumina is calcined, and real kilns
  recover part of it.
- **Heating coils:** resistors that turn EU into heat. The coil tier bounds the temperature as it does now,
  and coil discounts stop at the floor.
- **Overclocking:** a process bound by energy scales its rate with power at the authored energy a unit, as a
  perfect overclock or parallel operation does, and a step without an enthalpy keeps its authored energy at
  every tier. No step pays an overclock that doubles the energy of an operation each tier: on the aluminium
  cell that would cost 3.5 to 4.0 times real smelting at HV and 14 to 16 times at IV, the tiers where the
  scale places present-day industry. The floor is checked against the cheapest configuration a machine can
  reach.
- **Heat released:** lost by default, which is a sink, or recovered through a declared efficiency, with a
  temperature class not yet set. A pack can turn on a requirement that a process's heat be carried away, with
  overheating as the thermal counterpart of the voltage explosion. The requirement is off by default and
  offered through the API.
- **Storage:** batteries and capacitor blocks hold EU as declared device statistics, a policy. They are
  checked electrically: no more comes out than went in.

One EU is one kilojoule. The scale follows from the mass of a millibucket. As heat it lands the liquid fuels
in the middle of today's ladder near their present values, and at a third to a half of them once an engine's
efficiency is applied: a bucket of diesel, ten kilograms at 42.8 MJ/kg, carries 428,000 kJ of heat where the
code today gives 480,000 EU (1 mB for 15 ticks at 32 EU/t). Everything else moves. Gas fuels, the steam from
a millibucket of water, electrolysis and both ends of the liquid ladder change by factors of 2.4 to 185. The
figures are in [The energy scale against today's numbers](#the-energy-scale-against-todays-numbers).

*(proposed)* Enthalpy is tracked in millijoules: a table value given to a thousandth of a kilojoule a mole is
a hundredth of a joule a reaction unit, and joules would lose it.

## Network

The energy model was chosen by what it costs to deliver. Recipe data is not sent today: both sides register
the same recipes from the same code and scripts. A machine sends two flags when they change (active,
working enabled) in the tile-entity update packet. Progress, energy and tank contents reach only players
who have the machine's interface open.

- Tables derived at load (weights, compositions, enthalpies, compiled recipes) cost no packets, provided
  both sides derive them the same way: whole-number arithmetic and a defined iteration order.
- Client and server compare a digest of the derived tables at login.
- State that varies continuously belongs to machines, not to stacks. Ledger remainders and any machine
  temperature are sent to open interfaces only. No fluid or item stack carries a temperature or a
  composition: that would stop stacks from merging and put that state into every inventory update.

Real enthalpies on a fixed scale are therefore the choice: they are the richer model and add nothing to the
wire. Phases and hot variants stay distinct substances.

## Lookup at run time

| | Enumerate at load | Families at lookup | Variable contents |
| --- | --- | --- | --- |
| What it is | Every rule expands to stored recipes | A family is resolved and cached when a machine asks | Fluids carry a composition and machines compute outputs |
| Proof | Per recipe | Per rule, once | Per algorithm |
| Recipe viewer | As today | Enumerates families | Cannot list outcomes |
| Fixed-ratio automation | Works | Works | Breaks |
| Pipes, tanks, other mods | Unchanged | Unchanged | Tagged fluids do not merge |
| Load cost | Grows with substances × forms × variants | Small | Small |

Every rule, a family as much as a single reaction, expands to stored recipes at load, and variable contents
are not stored. Natural mixtures are a finite set of declared grades, each with an assay its separation rules
must balance against.

The measurements leave speed out of the choice. Lookup takes the same time on 100 recipes as on 10,000. A
stored recipe costs about 1.2 KB and 4 µs to register, so the 49,000 recipes of the measured pack come to
about 60 MB and a fifth of a second, 31,000 of them from three families (forming, recycling, ore
processing). Computing a recipe at lookup is as cheap: the furnace map does it today in 0.4 µs. Stored
recipes are chosen because the recipe viewer, fixed-ratio automation and a pack's removal or replacement of
one recipe all work on them unchanged. Resolution at lookup stays for maps whose inputs cannot be listed, as
the furnace, fluid canner, forming press and scanner maps do now.

## Cost at scale

What grows with the number of loaded machines today is polling. Every machine is updated every tick (traits,
covers), a running machine counts its progress and draws its energy every tick, and every emitter pushes its
voltage and amperage through its cable paths every tick. Simple machines already skip idle recipe logic
except on an input change and every twentieth tick.

Measured on this fork's recipe logic and a simple machine outside a world, on maps of up to 10,000 recipes:

| Step | Time | Allocated |
| --- | --- | --- |
| Lookup, on a map of 100 to 10,000 recipes | 0.1 to 0.35 µs | 0.6 KB |
| Start, the same recipe as last time | 0.5 to 0.8 µs | 1.5 KB |
| Start, a recipe that has to be looked up | 0.9 to 1.8 µs | 2.4 KB |
| Start with 16 in parallel | 2.3 to 3.7 µs | 9 to 10 KB |
| Completion | 0.4 to 0.7 µs | 1.5 KB |
| One tick of a running machine | 0.11 µs | none |
| One tick of an idle machine | 0.05 µs | none |

Lookup does not slow with the number of stored recipes. A start is cheap, and its costliest part is the
rebuild of the recipe for parallel operation. The ledger replaces that rebuild: its arithmetic alone costs 20
to 33 ns for one start and completion with three inputs and three outputs, and holds 48 bytes. Remainders
are saved with the machine and sent only to an open interface, so the number of players changes nothing.

Polling machines is cheap too. 5,000 running machines cost about half a millisecond of a 50 ms tick, and
5,000 idle ones a quarter.

### Networks today

How the networks behave, read from the code:

- **Energy:** every emitter pushes voltage and amperage into its neighbor on every tick. A cable looks up
  the routes from its position, which are cached until a neighbor or a connection of the network changes,
  and offers the amperage to each consumer in order of distance. For every route it uses, it visits every
  cable on the path twice: once to check the voltage limit, once to add the amperage and voltage to that
  cable's per-tick counters, which decide heating.
- **Fluid:** every pipe is a ticking tile entity with its own tanks. Every fifth tick a pipe that holds
  fluid offers it to its connected neighbors, except the one it last received from.
- **Items:** nothing travels over time. An insertion finds the destinations and delivers inside the call.
  The routes from a pipe face are rebuilt every 200 ticks and whenever the network changes.
- **Covers:** a conveyor acts every fifth tick and does nothing on the others.

Measured on the same code in an in-memory world, where reaching a neighbor is cheaper than in the game:

| Step | Time | Allocated |
| --- | --- | --- |
| Energy push through 1, 8, 32, 96 cables to one consumer | 0.07, 0.08, 0.24, 0.75 µs | none |
| Energy push through 32 cables to 16 consumers at 1 A each | 1.7 to 2.0 µs | none |
| The same, every consumer full | 0.19 µs | none |
| First push on a network of 96 cables and 16 consumers | 19 µs | |
| Fluid pipe, one tick, empty | 0.011 µs | none |
| Fluid pipe, one tick, in a line carrying fluid | 0.017 to 0.021 µs | 22 B |
| Item insertion, 1 to 64 pipes, routes reused | 0.07 to 0.18 µs | 0.07 to 0.13 KB |
| Item insertion that rebuilds the routes, 16 and 64 pipes | 0.9 and 3.5 µs | 1.3 and 3.2 KB |
| Conveyor, acting tick, 8 items moved | 0.13 to 0.16 µs | 0.3 KB |
| Conveyor, acting tick with nothing to move, and any other tick | 0.03 and 0.004 µs | none |

- An energy push costs 7 to 8 ns for each cable on the path and about 0.1 µs for each ampere delivered.
  About two thirds of it is the per-cable counters, not the routing.
- A fluid pipe costs its tick whether or not it holds fluid, so the cost follows the number of pipes. The
  check for retained fluid data is its hottest method, about a fifth of the tick.
- An item insertion is cheap. The rebuild every 200 ticks costs about 50 ns a pipe for each source face.
- The networks allocate almost nothing. Allocation comes from recipe starts.

These are lower bounds on the code's own work. They leave out what the game adds around it, which the next
measurement shows.

### A whole base on a server

Measured on a dedicated Cleanroom server with this fork's jar, no players, and one chunk-loading ticket. A
probe builds one kind of base in the spawn area, samples 200 server ticks, doubles the base and repeats until
the mean tick passes 50 ms. Every machine runs a 20-tick recipe throughout.

| Base | Size at a 50 ms tick | Cost a tick |
| --- | --- | --- |
| Machines running, fed directly | about 85,000 machines | 0.55 µs a machine |
| Machines powered through cables, 16 on each source and line | about 67,000 machines | 0.75 µs a machine |
| Machines each with a conveyor into a chest | about 56,000 machines | 0.87 µs a machine |
| Fluid pipes in lines of 16, carrying fluid | about 256,000 pipes | 0.19 µs a pipe |
| Item insertions, one a tick through 16 pipes | about 18,000 insertions a tick | 2.8 µs with its source and sink |
| Vacuum freezers, each a formed structure of seven tile entities | about 18,000 structures | 2.7 µs a structure |

- The cost of each part grows in a straight line with its size. Nothing falls off a cliff; a base lags
  because every unit pays every tick.
- A machine that stands idle half the time costs what a machine that never stops costs: 64,000 machines take
  32.6 ms a tick either way.
- A multiblock costs what its tile entities cost, 0.39 µs each. Six of a vacuum freezer's seven are hatches
  and buses, updated every tick with nothing to do. The periodic check of the structure is 0.5% of the
  samples and recipe logic about 4%.
- The server costs about five times the in-memory figure for a machine and ten times for a fluid pipe. The
  difference is the path to each tile entity, not its logic.
- With 128,000 machines, recipe logic is under a tenth of the samples. The rest is the game's tile entity
  loop, the machine holder, and each machine walking its own trait map and cover map every tick.
- With cable power, the largest share is finding the consumer: capability, cover and neighbor lookups on
  every push. The per-cable counters are a few percent.
- A fluid pipe's own tick, its check for retained fluid data and the game's loop and loaded-chunk test take
  most of its time.
- Item insertions spend a fifth of their time in hash map lookups and sort their routes on the way.
- Single ticks of 100 to 570 ms appear from about 8,000 units up, beside means still under 10 ms. The
  largest coincide with garbage collection. Others do not, and their cause is not established.
- A world with no players and no forced chunk stops updating its entities and tile entities after 300 ticks.
  That is the game's rule, and any scheduling has to keep to it.

By these numbers a base of 5,000 cable-powered machines with conveyors, 10,000 fluid pipes and 1,000 item
insertions a tick costs about 10 ms of a 50 ms tick, and a base five times that size no longer keeps up.

Event scheduling is part of this design, and this measurement is its case. Most of a machine's 0.55 µs is
the dispatch that reaches it every tick, which a machine that is not polled does not pay:

- An operation that has its power has a known completion tick. A central queue wakes the machine then;
  progress shown in an interface is computed from the start tick.
- A running machine is a registered load on an energy network that is event driven. The network balances
  supply and demand once, and tells its loads when supply fails, which keeps the loss of progress on a power
  failure.
- A storage level between two events is a rate and a time, evaluated when read; running empty or full is a
  scheduled event.
- Work in a tick then follows events (starts, completions, inventory changes, power changes) instead of
  machine count. Machines that need a tick keep one, by the same opt-in contract idle scheduling uses.
- A network with sources at different losses or fed by batteries, and an addon's container without a
  contract, stay polled as today (see [Decisions](#decisions)).

### A player watching

One client joined the same server from the same computer and was held 115 blocks over the middle of the
base, looking down, with every chunk of the base inside the view distance. The machines either ran without a
break, or each ran one recipe and stood idle as long, so that every machine changed state once a second.

| Machines | 8,000 | 16,000 | 32,000 | 64,000 |
| --- | --- | --- | --- | --- |
| Sent to the player, machines running without a break | nothing | nothing | nothing | nothing |
| Sent, machines starting and stopping | 0.33 MB/s | 0.64 MB/s | 1.25 MB/s | 2.45 MB/s |
| Client frames a second, machines running without a break | 934 | 269 | 19 | 0.7 |
| The same with machine sounds off | 1,312 | 1,140 | 1,010 | 402 |
| Client frames a second, machines starting and stopping | 174 | 52 | 2.5 | 0.9 |

- A base that runs without a break sends a watching player nothing, and the server's tick with the player is
  the tick without, within the spread between runs.
- A change of state is about 40 bytes and its own socket write: 66,000 writes a second for 64,000 machines.
  Nothing gathers the changes of a tick into one packet. On the server thread the chunk tracker and packet
  creation are 6 to 8% of the samples, 0.7 to 2 µs a change.
- The client gives out before the server. With 32,000 machines running, the server uses 19 ms of its tick
  and the client draws 19 frames a second.
- That loss is sound. Every running machine in the client's loaded chunks holds a looping sound, whatever
  its distance. The sound library walks every one of them, and the game asks it about each one every tick.
  With machine sounds off the same client draws 1,010 frames a second.
- A change of state rebuilds the mesh of its chunk section. With 8,000 machines changing once a second the
  client rebuilds 2,800 sections a second, nearly every section of the base every tick, and the chunk
  builders are 80% of its samples.
- The client updates every machine every tick, as the server does: 7 ms a client tick for 32,000 machines.
- Client and server shared one processor. While the client's chunk builders were busy the server's ticks
  took two to three times as long, with the same shares of samples in the same code. That is the test bed,
  not a cost of sending.

Decided from these numbers:

- State a client needs is sent as something it can compute from, a start tick and a duration, instead of a
  flag that flips; what must still be sent is gathered into one packet a chunk a tick.
- A change that only alters how a machine looks does not rebuild a chunk section.
- A machine sounds only where a player can hear it, and the number of sounds has a bound.
- A machine the server does not poll is not polled by the client either.

## Checked on paper

Two checks were worked through with every number before any code is written: the energy scale against this
fork's 40 generator fuels (31 with a reference value), its boilers, 35 of its decompositions and the melting
of five metals; and one chain from an ore block to a recycled part.

Both use a table of 128 reference values (enthalpies, heating values, molar masses, melting points and heat
capacities) compiled twice. 33 of them rest on a recalled or estimated figure in at least one compilation.
The six on which the two compilations disagreed were settled against fetched sources, two of them as
declared compositions of gas mixtures. The chain adds recalled and estimated values of its own.

For the energy scale a script reads today's numbers from this fork's source; the chain cites its lines by
hand. Independent reviews, one of the energy scale and two of the chain, recomputed the first version of
each check, and the figures on this page include their corrections. Figures added after the reviews were
checked again by script and not reviewed again: the large boilers, which were also read against the source,
the like-for-like decomposition ratios, and the revised digestion with its totals.

### The energy scale against today's numbers

With ten grams to a millibucket of liquid, one reaction unit to a millibucket of gas and one kilojoule to an
EU:

| | Today | On the scale |
| --- | --- | --- |
| Diesel | 480 EU/mB | 428 kJ/mB |
| Gasoline | 1,600 EU/mB | 434 kJ/mB |
| Light oil | 5 EU/mB | 427 kJ/mB |
| Creosote | 2 to 36 EU/mB, by the machine that burns it | about 370 kJ/mB, an estimated heating value |
| Methane | 112 EU/mB | 8.03 kJ/mB |
| Natural gas | 20 EU/mB | 8.2 kJ/mB |
| Steam | 0.5 EU/mB, 160 mB from a millibucket of water | 0.44 kJ/mB, 55.5 mB from a millibucket of water |
| Electrolysis of a bucket of water | 45,000 EU for 2,000 mB of hydrogen | at least 158,662 EU for 55,509 mB |
| Aluminium from its oxide, a piece | 1,500 EU, from sapphire | at least 44,715 EU |
| Melting a piece of iron | 1,680 EU | 1,870 kJ |
| Melting a piece of tin | 3,540 EU | about 159 kJ, from a recalled heat capacity |

- **Liquid fuels:** every petroleum liquid with a reference value holds 404 to 460 kJ a millibucket, where
  today they span 5 to 1,600 EU, and 3,200 with high-octane gasoline, which has no reference value. Nine of
  the 19 liquid fuels with a reference value stay within a factor of 1.5 of today if a generator converts
  all of the heat; at an assumed 33 to 38% for an engine each of them falls to 0.34 to 0.56 of today. The
  ladder inverts: crude oil gains 27 to 85 times and gasoline falls to 0.27. Refining no longer multiplies
  energy, so its reward has to come from which engines accept a fuel and how well they convert it.
- **Gas fuels:** at one reaction unit a millibucket they carry 5 to 41% of today's EU a millibucket. A
  median of 11.25 units a millibucket would reproduce today at full conversion, but no single size
  reproduces every gas: the size that would match today runs from 2.44 units for natural gas to 21.85 for
  coal gas.
- **Steam:** no heat engine turns more than 20.1% of the heat of steam at 100 °C into work against 25 °C. A
  millibucket of water boiled holds 24.4 kJ by this design's rule, 25.7 kJ as steam at 100 °C, and gives at
  most 4.9 EU, or 5.2 on the second figure, where today's boiler and turbine give 80. The efficiency of a
  power station needs steam that is hot and under pressure, which this model carries as a substance of its
  own.
- **Decomposition:** of 35 decompositions compared like for like, 33 absorb heat. The floor exceeds today's
  cost for 25 of them, and its median over the 33 is 3.5 times today's cost. Light metals and silicon rise
  3.0 to 29.8 times. Today already pays the floor for galena, chalcocite, chalcopyrite, sphalerite, octane,
  hydrochloric acid, hydrogen sulfide and ammonia.
- **Melting:** today's cost follows the element's mass number and the heat runs the other way, as iron and
  tin show. The blast furnace charges 106,080 EU to turn aluminium dust into an ingot, 69 times its heat.
- **Today's numbers disagree with each other:** one coal makes 32,000 mB of steam under a bronze large
  boiler and 144,000 under a high-pressure small boiler. Creosote has seven values. A tungstensteel large
  boiler with the steam turbine returns twice the EU a combustion fuel gives in its own generator, and eight
  times for a semi-fluid fuel.
- **Energy gained today:** a search over 1,259 recipes of this fork for a chain that returns more EU as fuel
  than it draws finds none from water and overworld air without fusion. With fusion the same inputs return
  up to 57 times what they draw, and daylight on a solar boiler returns EU for none. Charcoal, wood and crops
  are fuels in their own right. The gains from the air of another dimension and from mined salt and sulfur,
  and the largest ratios elsewhere, rest on the large boiler's doubling and on recipes that create matter or
  skip the energy of a reaction. Nitration turns 5,000 mB of benzene into 8,000 mB of nitrobenzene worth 5.8
  times the benzene's EU. The fertilizer recipes turn one sulfur into one extra calcite and two carbon. A
  loop through salt and sulfuric acid splits a bucket of water for 18,200 EU where electrolysis costs
  45,000, with every element conserved. The first two fail this design's element check. The third fails its
  energy check: the floors of the loop's steps cannot sum to less than the 158,662 EU of the net reaction.
- **In play:** the largest floor for one piece is silicon's 46,694 EU, 73 seconds at 32 EU/t, so no process
  leaves the range of seconds to minutes. What changes in kind is flow. A bucket of fuel gas runs an LV
  turbine for 0.6 to 13.7 seconds at 33%, and a bucket of water gives 55.5 buckets of hydrogen. By this
  design's rule for steam, a turbine at LV needs 73 mB a tick at full conversion and at least 362 at the
  ceiling, where a small boiler makes 6 to 30, and a solar boiler's 6 to 18 mB a tick would be 53 to 158
  times the sunlight on one block face.

### An aluminium chain end to end

The chain starts at a bauxite ore block with a declared grade (gibbsite, boehmite, hematite, kaolinite,
rutile and quartz by parts) and runs through crushing, washing, digestion in caustic liquor at 245 °C in a
multiblock or at 145 °C in a single block, precipitation with the liquor returned, calcination, electrolysis
with carbon anodes, casting, a plate, rod, foil and bolt, an assembled rotor, its recycling, and the fuel for
the generator. Each step was written as a balanced transformation in quanta, with what a start from an empty
ledger emits, the ledger after 1, 10, 100 and 1,000 operations, its enthalpy, its machine class and its
binding. Two reviews, one of the chemistry and one of the design, corrected it.

What held:

- **Exactness:** every reaction balances in elements and in quanta; digestion moves 83,011,919 q on each
  side. Every remainder stays under one piece or millibucket. The liquor loop is exact, and so is what it
  loses: 8 units of sodium hydroxide a formula unit of bauxite leave in the red mud, one dust in 37.23
  pieces of ore.
- **The scale:** bound at industry's efficiency for the cell and the digester, and with no heat recovery in
  the calciner, one ingot from ore takes 100,567 EU, or 97,729 to 109,318 by route and heat recovery.
  Industry spends about 100,000 kJ on the same 1.44 kg, and this fork charges 113,110 EU today, 106,080 of it
  in the blast furnace. The cell's reaction floor is 5.883 kWh/kg, or 5.981 with the metal tapped at 960 °C,
  against a published theoretical minimum of 5.99. A cell drawing 120 EU/t at MV is 2.4 MW, about two real
  pots, and MV is where aluminium opens today.
- **Yield follows chemistry:** two pieces of this bauxite hold 0.544 ingot of aluminium. Digestion recovers
  0.507 at 245 °C and 0.453 at 145 °C, against 0.8 or 1.5 a block today. A multiplier of 2 gives about one
  ingot a block.

The chain also showed where a rule was missing. Those that have been decided since are in
[Ore](#ore), [Mass at every scale](#mass-at-every-scale) and [Energy](#energy); the rest are in
[Open questions](#open-questions).

## Tier scaling and the history of industry

Two studies bear on what a tier buys: a factory model that scores rules against the two goals of play, and a
reading of three centuries of industrial efficiency. Rules they suggest that are not decided are under
[Rules not yet decided](#rules-not-yet-decided-proposed).

### The factory model

The model builds the cheapest factory, in whole machines, for 432 situations: nine tiers from the steam age
(ST) to UV, three scales of demand, four sets of what is at hand and four kinds of player, over 23 steps, 7
products, 6 fuels and 11 engines in single blocks of 1 A, multiblocks of 16 A and plants of 64 A. Prices
turn power, machines, capital, deposits used up and server time into one cost, and nine more sets of prices
each move one price to an end of its range. Tier pull asks whether one machine of tier T beats the four of
T−1 that do its work by 2% of their cost; net pull is the mean saving a step. The model also reads a tier's
factory at 64 times its demand (the share of the tier's own machines, how many sit two tiers below the
highest, its share of a 50 ms server tick), the routes that win over 90% of the situations where a choice is
won, and the front that binds first at four times the demand.

The model has no wear. Capital is paid once, and no machine has upkeep but the nuclear house load and the
standing wall loss, so time is a free axis for every other machine. Today it is not, for turbines and
computers: a large steam turbine's steel rotor lasts 12.7 hours and 6.5 ingots of steel vanish an hour,
0.15 to 0.7% of its output in energy (2 to 3% for stainless steel), and an HPCA's coolers use up coolant.
Maintenance costs about 0.0002 ingot of tool wear an hour of running, and a full-auto hatch makes it a cost
paid once. Against the margins the model reports these move no verdict: the last step that loses, flotation
at EV, loses by 0.021 to an HV multiblock whose maintenance costs a small fraction of that. The model also
prices a
steam-age machine's pieces like any other, while steam-age plates are hammered by hand or in the steam forge
hammer at 1.5 to 2 ingots a plate, plus the tool's wear; whether LV then beats the steam age has not been
run.

### The earlier rules on the model

Under the earlier rules, with the model's completions of what they left open (capital four times a tier,
today's carriers, tanks, miners and rigs), a machine of tier T never beats four of T−1 under any set of
prices. No tier has a step that wins by 2%, every tier has one that loses, and the mean net pull is −0.512.
At 6 of 6 tiers from HV most machines sit two tiers or more below the highest, as copies two to three tiers
down, and at UV and 64 times its demand the factory holds 7,214 machines and takes 47.6% of a server tick.
The causes:

- Steps bound by energy break even exactly: one machine of T does the work of four of T−1 at the same energy
  a unit for four times the capital, and recovery, zero by default, lowers nothing.
- Work steps paid the overclock, twice the energy a unit for twice the rate, and lose by 1.000 from MV.
- Tanks stop growing at IV and carriers at today's caps, and below its cap the conveyor grows 2 to 3 times a
  tier from HV, while capital grows four times: precipitation loses 0.25 at MV and 2.93 at UV.
- Extractor ladders stop at EV and LuV: at UV 4,333 gas rigs and 1,771 miners spend 69% of the server time.

Of the causes, only the overclock and the zero recovery were decided rules that have since changed; rate
following power at the authored energy stays decided, and the rest completed open items. An ablation of 783
runs adds the changes of the study's recommended set, from which the decisions were drawn, in eight groups,
and no single group stops any tier from losing:

- The 16 of 256 combinations that leave none losing and none two below all hold four groups: work steps
  without the overclock; recovery, yield and capital by tier; carriers past caps; vessels and plant floor.
- The smallest set by parts holds seven, each needed: authored work energy at every tier, a steam-age work
  machine at a quarter of LV's draw, the tier's exchanger, a flotation yield rising with tier, capital
  `4^0.65` a tier, carriers four times a tier past today's caps and vessels four times a tier.
- Built up in order, recovery, yield and capital make 6 of 8 tiers beat, and work steps, vessels and
  carriers then clear every loss. The smallest set still takes 27.9% of a server tick at 64 times; deposits
  by reach, extractors that follow power and generation by engine bring it to 0.95%.

### The rules as decided on the model

The model carries fifteen decisions directly: the standing wall loss, the retired overclock, recovery by the
tier's exchanger, generator efficiency, economy of size, a merged plant's floor, nuclear energy, deposits by
reach and its growth a tier, lean bodies, the deep miner, carriers past today's caps, free covers, voiding
and the capture of carbon dioxide. A separate run applies the kept inventory's time scale. The energy
network, most of the chemistry model, the fired heater, the scarcity gates, the pace of operations and a
plant's own cost lie outside it. It also carries four readings beyond the text of the decisions, listed under
[Readings the scores lean on](#rules-not-yet-decided-proposed). Against the earlier rules, with beats, losses
and the count two below holding in all ten sets of prices:

| Score | Earlier rules | As decided, with the four readings |
| --- | --- | --- |
| Tiers where a machine of T beats T−1 by 2% | 0 of 8 | 8 of 8 |
| Tiers where one loses by 2% | 8 of 8 | 1 of 8 |
| Net pull a step, mean | −0.512 | 0.041 |
| Tiers from HV with most machines two below | 6 of 6 | 0 of 6 |
| Machines a step, median from HV | 7 | 1 |
| Largest share of a server tick, 64 times | 47.59% | 0.90% |
| Cost without a tier's machines over with them, 64 times | 1.136 | 2.083 |
| Process machines of the tier itself, 64 times | 23% | 63% |

Read strictly, without the four readings, 8 of 8 tiers still beat and 2 lose, LV and EV. Net pull is then
0.035, the largest share of a server tick at 64 times 1.16%, and most extractors sit two below at 1 of 6
tiers from HV.

Net pull is 0.030 at LV, 0.077 at MV, 0.031 to 0.060 from HV to ZPM and 0.007 at UV. What is left:

- **Flotation at EV** loses by 0.021, in 8 of 10 sets of prices. Below its cap the conveyor keeps today's
  ladder, 192 items/s at EV against HV's 64, so tailings hold back the EV multiblock and the single block
  left loses to the HV multiblock on capital. For the same reason the work steps at EV and IV are only even
  (from LuV they are even under either ladder), and at LuV, ZPM and UV only 45, 45 and 41% of process
  machines are of the tier itself. The overclock decision's stated effect, that no tier loses to the tier
  below, is not yet met.
- **UV** pulls weakly, 0.007: recovery reaches its cap of NTU 19 there, and nothing opens at ZPM or UV.
- **Elsewhere:** with a piece of LV plate at 5,000 EU instead of 100,000, no LV step beats the steam age by
  2%. The Bayer plant takes 81% of aluminium refining, and in two sets of prices the carbon anode (92%) and
  the plant (96 to 100%) pass 90%. The first front is generation from LV to EV and a deposit's life from IV
  to UV; none binds in the steam age.
- **Kept inventory:** at the decided time scale of 1,000 a 48-hour residence is 3,456 ticks, where the
  content holds 800, a scale of about 4,320. Applied, it moves net pull to 0.044 and the server share at 64
  times to 0.94%, and nothing else.

### Gates

A gate test raised minimum machine tiers (by gate material, by history's creep limit on hot steps under
pressure, and by one or two tiers for every step) and priced gate material into capital, over the earlier
rules and over the study's recommended set. An independent review checked it.

- Gates set what a tier opens, not whether it beats the tier below: no compared pull changes, and no tier
  beats under the earlier rules. This is by construction: the model compares only steps open at both tiers
  and leaves out products only the higher tier makes, so it cannot score what a gate opens. Machines pin at
  the gate, then sit two below again two tiers later.
- Gates strengthen single winners, those by label most: raising every opening one or two tiers makes
  building at the gate the policy in 83% and 95% of won situations; even the creep gate lifts reforming from
  73% to 84%.
- Gate material priced into capital at its energy a piece (34,000,000 EU for platinum metals) makes LuV and
  ZPM lose; a surcharge needs each tier's gate to cost less than four times the tier below's.
- History's gates were conditions a material made reachable, never minimums by label: a ceiling on
  temperature, pressure or purity, below which a process ran, only worse, behind a cost of access that fell.
  Gated routes mostly ran beside the old ones.

### The history of industrial efficiency

A catalog of 1,201 advances and 292 dated series was read against the tiers. A tier is about 28 years, with
20.3 and 32.3 as bounds: best-practice unit size grew fourfold in a median 27.6 years, and a generation held
the frontier a median 27. An era starts when best-practice steam first reached the tier's efficiency: 1819
for ST (4.8%), 1881 to 1883 for LV (12.1%), 1916 for MV (22.2%), 1943 for HV (33.5%), 1952 for EV (37.5%)
and 1982 for IV (43.6%). LuV's 49.7% is not yet reached (49.37% in 2022); ZPM and UV lie beyond history. The
game's ladder was calibrated on those engines, so this clock dates the tiers and does not test them.

Gate materials arrive in history's order up to EV: Bessemer steel in 1856, aluminium in 1888, stainless
steel in 1913, titanium in 1948. Tungsten's (1868 to 1926) come two to four tiers early, and those above IV
are scarcity rules. Typical units and US fleets today sit at HV to IV, the largest units are IV multiblocks
of 4 to 16 A, and best practice stands at the threshold of LuV. The laws that bear on the design:

- **Unit size:** every other process front grew more slowly than a fourfold step a tier: bounded efficiency
  1.54 times a tier, energy a unit 1.30 to 1.35, a machine's speed 2.24, labour 2.2. Machines a unit of
  output fell at the unit-size rate, as the game's count does.
- **Shares of a limit:** a bounded efficiency follows a logistic in its share of the limit. Steam's odds
  against Carnot doubled every 28 years to 1834 and every 67 to 89 years after 1957, when materials held the
  temperature; above IV a tier buys a few points, and only with a new hot material.
- **The floor:** energy a unit fell 1.2 to 1.9 times a tier and its excess over the floor about 0.63 times a
  tier (0.30 to 0.71), fastest after a route opened.
- **Generations** held the frontier about 27 years, entered at about 2.5 times the old best and doubled
  within their life.
- **Routes coexisted:** in 18 of 26 recorded share cases old and new each held 10% or more for 15 years or
  more; a second route survived mostly where the newcomer needed something the incumbent did not or gave up a
  grade, 16 of 18 coexisting cases against 2 of the 5 fast takeovers, a weak contrast in which no single
  reason separates the two.
- **Averages** trailed best practice by 0.4 to 2.0 tiers (median 1.3), so a single block can stand for an
  era's average and a multiblock for its best practice.
- **Carriers** grew 2.9 to 8.2 times a tier until a cap outside or a limit inside stopped them, and none
  grew past its stop at its earlier rate; carriers four times a tier past today's caps depart from history.
- **One unit driven harder** paid energy a unit for rate in history's two cases, blast furnaces and
  electrolysis, both bound by energy and neither a work step: information on the decided rate rule. On the
  model a price of rate is inert: the optimum keeps nearly every such step at its rating.

### Rules not yet decided *(proposed)*

Each is a change the results suggest and the decisions do not make.

- **Carriers four times a tier from LV:** the conveyor and the pipe grow four times a tier from today's LV
  values, reading literally the decision's stated effect that conveyors and pipes keep pace with power. No
  tier then loses in any set of prices, 79% of process machines are of the tier itself (87, 87 and 80% at
  LuV, ZPM and UV) and net pull rises from 0.041 to 0.048, every other score within 0.01; the conveyor alone
  does it. It costs conveyor capacity 2 to 8 times the decided ladder from HV (up to 128 times today's at
  UV): 131,072 items/s at UV, 42 times the largest bulk berth.
- **A flotation yield** of 0.85 at LV, rising 0.03 a tier to 0.97, clears the loss at EV instead, but leaves
  LuV to UV near 40% of their own machines and declares a loss of yield no decision makes.
- **Route age:** a step bound by energy pays its excess over the floor times `1 + 0.72^n`, n tiers after its
  route opened, with steam-age routes exempt. With the carriers it lifts UV's net pull from 0.011 to 0.020
  and cuts the commonest route winner from 66% to 62%, at 1.30% of a server tick at 64 times against 0.90%
  and more generators at MV and EV. History's new routes stood 2.2 to 11.4 times above their mature excess.
- **Minimum tiers from conditions:** each tier's gate material sets a ceiling, a temperature with a pressure
  for pressure parts and a fired temperature for furnaces, above which a step needs electric heat; a step's
  minimum tier is the lowest whose ceiling covers its conditions. The steam ladder already ties 260 °C to
  carbon steel and 540 °C to Cr-Mo steel. It is history's form of a gate, unscored.
- **Generator capital,** a fix to the model: it prices a steam generator by its rating against one ampere of
  its tier, so a 260 °C generator at EV costs a single block's 404 pieces where its 16 A boiler makes it a
  multiblock of 3,235. Priced as multiblocks from MV, steam generators move no headline score, and under
  route age EV builds 9 generators of 540 °C, not 13 of 260 °C.
- **Readings the scores lean on:** the model carries four readings beyond the text of the decisions: a
  steam-age work machine at a quarter of LV's draw, read from the overclock decision's stated effect, without
  which crushing and washing lose at LV by 0.025; rigs that follow power from MV, where the decision names
  miners only, without which the server share at 64 times is 1.28%; sodium hydroxide bought at chlor-alkali
  energy, which no decision names, without which only the free axes and the cost ratio at 64 times move
  (2.083 to 2.086); and capital exponents of 0.7, 0.7 and 0.5 for generators, extractors and carriers,
  against the decision's 0.65, which move no verdict. Wall-loss coefficients of 6.7 and 17 W/(m² K) move no
  verdict either. No run isolates reservoirs of oil and gas that run dry: every run of the decided rules
  keeps them finite. A gate by scarcity has no form yet; the one tried, material priced at its energy a
  piece, makes LuV and ZPM lose.

## Authoring *(sketch, not an API)*

```groovy
substances {
    substance('alumina') { formula 'Al2O3'; enthalpy(-1675.7) }
    mixture('sodium_hydroxide_solution') { part 'sodium_hydroxide', 1; part 'water', 1 }
    boundary('wastewater')
}

transformations('aluminium') {
    reaction('2 Al(OH)3 -> Al2O3 + 3 H2O') { via ROASTER; temperature 800 }
    forming('plate') { from 'ingot'; via BENDER }
}
```

Quantities are never written. A reaction that does not balance is an error with its source location, and
compiled recipes are published through the owned groups of [typed definitions](typed-definitions.md).

## Extension

Elements, substances, forms, machine classes, families, policies and checks are registered through
namespaced declarations. An addon adds a form or a family the way the core does, and its sources, sinks and
boundaries appear in the same load report.

## Measurements

Done:

- The screening above, and the whole-piece batch sizes in the table.
- The element table in the code counts nucleons. Against standard atomic weights it is off by a median of
  0.4%, and by 7.5% for boron.
- The ledger arithmetic, and lookup, start, completion and tick costs on this fork's recipe logic, in
  [Cost at scale](#cost-at-scale). Start times varied by up to a factor of two between runs; the bytes
  allocated did not.
- The energy, fluid and item networks and a conveyor cover, in [Networks today](#networks-today), with a
  flight recording of each network for the shares of time.
- Six kinds of base on a dedicated server, each scaled until the tick falls behind, in
  [A whole base on a server](#a-whole-base-on-a-server), with a flight recording of every stage.
- The machine base again with one player watching it, in [A player watching](#a-player-watching), with
  flight recordings of the server and of the client, and the client's machine sounds on and off.
- The energy scale against 105 fuel, boiler, decomposition, melting and round-trip rows of this fork, and an
  aluminium chain worked step by step from an ore block to a recycled part, in
  [Checked on paper](#checked-on-paper). Neither ran in the game.
- The conversions between forms, in [Forms and conversions today](#forms-and-conversions-today): 14,300
  recipes in the population below turn one material from some forms into others, and 13,490 of them have a
  declared amount on both sides. The generators of this fork differ from upstream 2.8.10 in no ratio; they
  add fluid solidifier recipes for more forms at the same fractions.
- The recipe population of Supersymmetry 0.2.0.1-patch2 on a dedicated server, read after every script had
  run: 49,154 recipes in 171 maps, 16 of them empty and 50 with fewer than 20, over 3,899 materials. Mod
  code registered 32,614 and scripts 16,540.

  | Shape | Recipes | From mod code | From scripts |
  | --- | --- | --- | --- |
  | Forming: one material from one form into another | 14,300 | 13,873 | 427 |
  | Recycling | 11,506 | 10,350 | 1,156 |
  | Ore processing | 5,444 | 4,745 | 699 |
  | Everything else | 17,904 | 3,646 | 14,258 |

  The three family shapes are 64% of all recipes and 89% of those from mod code. A recipe has a median of 2
  inputs and 3 at the 90th percentile; 26% carry a circuit and 5% a chanced output. The pack runs upstream
  GregTech 2.8.10 with GroovyScript 1.4.3, so the counts describe upstream's maps and generators, not this
  fork's. Shapes are assigned from ingredient names and are approximate.

To do:

- Several players, a player on another computer over a real connection, and other kinds of machine,
  multiblock, cover and pipe.
- The size of a pack's declarations, to decide whether a server can send them to clients.

## Open questions

Two questions shape every number:

- **What a tier buys:** as decided, a tier buys throughput at the same energy a unit, a better heat
  exchanger, capital that falls a unit of capacity with size, a standing loss that falls with size, a hotter
  engine, a deposit's reach and carriers that keep up. On the factory model one machine of a tier then beats
  four of the tier below at 8 of 8 tiers, and few machines sit two tiers below the highest (see [Tier
  scaling and the history of industry](#tier-scaling-and-the-history-of-industry)). Still open: flotation at
  EV loses while the conveyor keeps today's ladder below its cap, UV buys almost nothing once recovery
  reaches its cap and nothing opens at ZPM or UV, and the constraint each tier makes a factory solve next is
  of two kinds only, generation from LV to EV and the life of a deposit from IV to UV, with nothing binding
  in the steam age.
- **One best route:** every route between the same substances has the same net enthalpy, so conservation
  removes the outliers that made one route the answer. On the factory model, under the rules as decided and
  at base prices, no route takes more than 90% of the situations where its choice is won, and the commonest
  winner takes 66% on average; what is at hand and the scale of demand decide which route wins. Still open:
  in two of the ten sets of prices the carbon anode (92%) and the Bayer plant (96 to 100%) pass 90%, the
  plant takes 81% of aluminium refining at base prices while the form of its own cost is not set, and routes
  stay plural in play only if the world makes fuels, water and distance uneven, which the model assumes and
  does not show.

Two concepts are under test for fit and are not part of the model yet; the decisions on product slates,
boiling points in a separation, liquefied cuts and surrogates apply to them once they are adopted. They are
worked on a second chain, from crude oil to fuels and a plastic, beside the concepts already in the model:

- **Generated separations:** a separation is generated from a mixture's declared parts and one property of
  them, such as boiling point or density. A single block draws one cut and a multiblock all of them.
- **Selectivity as a network:** a process with several products is a set of balanced reactions with exact
  shares, which its conditions may shift.

Rules the aluminium chain found missing:

- **A loop needs a start:** conservation proves that nothing is created, not that a chain can begin. A
  liquor loop that consumes a product only the loop makes balances, and the load report passes it. The model
  needs start-up transformations for circulating and kept inventories, and a report of substances that
  cannot be reached from declared sources.
- **What a better machine recovers:** bonuses recover a declared loss, and a physically complete chain
  declares none. Where a loss is authored, how a minimum tier is proposed, and at which tier a recovery is
  complete are not stated.
- **Machine class from physics:** phases, temperature and catalyst do not tell settling from precipitation
  or electrolysis from smelting; kind, pressure and driving force are needed too.
- **Continuous rates:** the cell runs 0.59 units a tick at 30 EU/t and the turbine 0.54 at 32 EU/t, so a
  rate is not a whole number of units and a gas output is due every tick. A rate needs a definition (a rate
  vector from a start tick, with progress toward the next unit kept in the ledger).
- **Kept inventories and plants:** who pays to charge an inventory, what returns when the machine is broken,
  how a slow loss is written, and which steps a plant may merge are not stated. The same holds for tools and
  turbine rotors, which no recipe recycles today: whether a worn part recycles by the durability it has
  left, or leaves residue when it breaks.
- **Mixtures:** solid mixtures and suspensions have no counting rule. The parts of one piece or one
  millibucket of a mixture are not whole quanta, so an assay lists substances and mixtures, never a
  mixture's parts. Every route makes its own liquors and muds unless separations emit pure substances or
  shared grades, and a mixture handed between machines strands up to one formula unit.
- **Fixed-ratio inputs:** a pattern works only rounded up, with a bleed and an overflow. Rounded down, the
  slot fills with unreacted input.
- **Fuels and gases without a formula:** a boundary has no heat of combustion and a boundary gas no mass.
  Natural fuels need a declared grade with a surrogate composition and an enthalpy.
- **Wastes:** one ingot leaves 4.4 pieces of tailings, 1.5 of clay, 1.2 of red mud, 8,005 mB of steam and
  4,003 mB of carbon dioxide. Steam needs a consumer or a declared default sink of its machine class, and
  each waste a slot: the classes need more slots than today's machines have, and a trim to today's slots is a
  sink each class would have to declare.
- **The grade of recovered heat:** a heat engine's ceiling is decided, and a plant pays its hottest member's
  floor, but heat a machine releases and recovers through a declared efficiency has no temperature class yet,
  so what it can pay for is not stated.
- **Substance identity and data:** a formula names neither phase nor polymorph. Calcination takes 185 kJ a
  mole with its water as steam and 53 as liquid, and pyrite and marcasite, one formula, differ by 4.2 kJ a
  mole. A hot or molten substance needs a declared state. Values smaller than their uncertainty can change
  sign between sources, and some steps have no value at all: the desilication product of digestion has no
  enthalpy, so that step is unproven. *(proposed)* Atomic weights and thermochemical data ship as one pinned
  table with its provenance.

Rules the count of wear found missing:

- **Maintenance:** a GregTech modifier the rules do not yet place. A plain maintenance hatch starts with all
  six problems, and one arises every 83 hours of running. Each unfixed problem lengthens an operation by 10%
  and shortens a generator's fuel by 10%, and the machine stops above five. A fix costs about 0.0002 ingot of
  tool wear an hour, or a duct tape. The configurable hatch runs 10% faster with problems three times as
  often, or 10% slower with a fifth, a rate dial that rate following power does not allow, and at its fastest
  it gives a generator 11% more EU a millibucket. The full-auto and cleaning hatches never have problems,
  making the axis free once bought, as the two free covers do. Whether maintenance stays as a named policy,
  is replaced or goes is not set.
- **Turbine rotors:** once a generator's efficiency is a policy, a rotor's efficiency and power have no role
  of their own. Whether rotors stay as the generator's wear, and at what rate, is not set.

Also open:

- What a digest mismatch at login does: refuse, or warn.
- How natural mixtures get assays without multiplying fluids.
