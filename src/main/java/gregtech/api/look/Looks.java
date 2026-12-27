package gregtech.api.look;

import gregtech.api.GTValues;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The looks GregTech names in code both sides run: one {@link LookKey} for each cube renderer of
 * {@code gregtech.client.renderer.texture.Textures}, under the same name. The client binds each to that renderer; a
 * server loads no client class for them.
 */
public final class Looks {

    public static final LookKey BRONZE_PLATED_BRICKS = LookKey.gregtech("casings/solid/machine_bronze_plated_bricks");
    public static final LookKey PRIMITIVE_BRICKS = LookKey.gregtech("casings/solid/machine_primitive_bricks");
    public static final LookKey COKE_BRICKS = LookKey.gregtech("casings/solid/machine_coke_bricks");
    public static final LookKey HEAT_PROOF_CASING = LookKey.gregtech("casings/solid/machine_casing_heatproof");
    public static final LookKey FROST_PROOF_CASING = LookKey.gregtech("casings/solid/machine_casing_frost_proof");
    public static final LookKey SOLID_STEEL_CASING = LookKey.gregtech("casings/solid/machine_casing_solid_steel");
    public static final LookKey CLEAN_STAINLESS_STEEL_CASING =
            LookKey.gregtech("casings/solid/machine_casing_clean_stainless_steel");
    public static final LookKey STABLE_TITANIUM_CASING =
            LookKey.gregtech("casings/solid/machine_casing_stable_titanium");
    public static final LookKey ROBUST_TUNGSTENSTEEL_CASING =
            LookKey.gregtech("casings/solid/machine_casing_robust_tungstensteel");
    public static final LookKey STURDY_HSSE_CASING = LookKey.gregtech("casings/solid/machine_casing_sturdy_hsse");
    public static final LookKey PALLADIUM_SUBSTATION_CASING =
            LookKey.gregtech("casings/solid/machine_casing_palladium_substation");
    public static final LookKey INERT_PTFE_CASING = LookKey.gregtech("casings/solid/machine_casing_inert_ptfe");
    public static final LookKey PLASCRETE = LookKey.gregtech("casings/cleanroom/plascrete");
    public static final LookKey FUSION_TEXTURE = LookKey.gregtech("casings/fusion/machine_casing_fusion_hatch");
    public static final LookKey ACTIVE_FUSION_TEXTURE =
            LookKey.gregtech("casings/fusion/machine_casing_fusion_hatch_yellow");
    public static final LookKey GRATE_CASING = LookKey.gregtech("casings/pipe/machine_casing_grate");
    public static final LookKey HIGH_POWER_CASING = LookKey.gregtech("casings/computer/high_power_casing");
    public static final LookKey QUANTUM_CASING = LookKey.gregtech("casings/quantum/quantum_casing");
    public static final LookKey QUANTUM_CONTROLLER_FRONT_INACTIVE =
            LookKey.gregtech("casings/quantum/controller_front_inactive");
    public static final LookKey QUANTUM_CONTROLLER_FRONT_ACTIVE =
            LookKey.gregtech("casings/quantum/controller_front_active");
    public static final LookKey QUANTUM_CONTROLLER_ACTIVE = LookKey.gregtech("casings/quantum/controller_active");
    public static final LookKey QUANTUM_CONTROLLER_INACTIVE = LookKey.gregtech("casings/quantum/controller_inactive");
    public static final LookKey QUANTUM_PROXY_INACTIVE = LookKey.gregtech("casings/quantum/proxy_inactive");
    public static final LookKey QUANTUM_PROXY_ACTIVE = LookKey.gregtech("casings/quantum/proxy_active");
    public static final LookKey QUANTUM_EXTENDER = LookKey.gregtech("casings/quantum/extender");
    public static final LookKey QUANTUM_EXTENDER_ACTIVE = LookKey.gregtech("casings/quantum/extender_active");
    public static final LookKey QUANTUM_INDICATOR = LookKey.gregtech("casings/quantum/quantum_indicator_disconnected");
    public static final LookKey QUANTUM_INDICATOR_CONNECTED =
            LookKey.gregtech("casings/quantum/quantum_indicator_connected");
    public static final LookKey QUANTUM_INDICATOR_POWERED =
            LookKey.gregtech("casings/quantum/quantum_indicator_powered");
    public static final LookKey STEAM_CASING_BRONZE = LookKey.gregtech("casings/steam/bronze");
    public static final LookKey STEAM_CASING_STEEL = LookKey.gregtech("casings/steam/steel");
    public static final LookKey STEAM_BRICKED_CASING_BRONZE = LookKey.gregtech("casings/steam/bricked_bronze");
    public static final LookKey STEAM_BRICKED_CASING_STEEL = LookKey.gregtech("casings/steam/bricked_steel");
    public static final LookKey PRIMITIVE_PUMP = LookKey.gregtech("casings/pump_deck");
    public static final LookKey WOOD_WALL = LookKey.gregtech("casings/wood_wall");
    public static final LookKey MAGIC_ENERGY_ABSORBER = LookKey.gregtech("casings/magic/absorber/normal");
    public static final LookKey MAGIC_ENERGY_ABSORBER_ACTIVE = LookKey.gregtech("casings/magic/absorber/active");
    public static final LookKey DRUM_OVERLAY = LookKey.gregtech("storage/drums/drum_top");
    public static final LookKey CRAFTING_TABLE = LookKey.gregtech("casings/crafting_table");
    public static final LookKey GRATE_CASING_STEEL_FRONT = LookKey.gregtech("casings/pipe/grate_steel_front");
    public static final LookKey COAL_BOILER_OVERLAY = LookKey.gregtech("generators/boiler/coal");
    public static final LookKey LAVA_BOILER_OVERLAY = LookKey.gregtech("generators/boiler/lava");
    public static final LookKey SOLAR_BOILER_OVERLAY = LookKey.gregtech("generators/boiler/solar");
    public static final LookKey PRIMITIVE_PUMP_OVERLAY = LookKey.gregtech("multiblock/primitive_pump");
    public static final LookKey PRIMITIVE_BLAST_FURNACE_OVERLAY =
            LookKey.gregtech("multiblock/primitive_blast_furnace");
    public static final LookKey COKE_OVEN_OVERLAY = LookKey.gregtech("multiblock/coke_oven");
    public static final LookKey MULTIBLOCK_WORKABLE_OVERLAY = LookKey.gregtech("multiblock/multiblock_workable");
    public static final LookKey BLAST_FURNACE_OVERLAY = LookKey.gregtech("multiblock/blast_furnace");
    public static final LookKey IMPLOSION_COMPRESSOR_OVERLAY = LookKey.gregtech("multiblock/implosion_compressor");
    public static final LookKey MULTI_FURNACE_OVERLAY = LookKey.gregtech("multiblock/multi_furnace");
    public static final LookKey PYROLYSE_OVEN_OVERLAY = LookKey.gregtech("multiblock/pyrolyse_oven");
    public static final LookKey VACUUM_FREEZER_OVERLAY = LookKey.gregtech("multiblock/vacuum_freezer");
    public static final LookKey DISTILLATION_TOWER_OVERLAY = LookKey.gregtech("multiblock/distillation_tower");
    public static final LookKey CRACKING_UNIT_OVERLAY = LookKey.gregtech("multiblock/cracking_unit");
    public static final LookKey LARGE_CHEMICAL_REACTOR_OVERLAY = LookKey.gregtech("multiblock/large_chemical_reactor");
    public static final LookKey LARGE_COMBUSTION_ENGINE_OVERLAY =
            LookKey.gregtech("multiblock/generator/large_combustion_engine");
    public static final LookKey EXTREME_COMBUSTION_ENGINE_OVERLAY =
            LookKey.gregtech("multiblock/generator/extreme_combustion_engine");
    public static final LookKey FLUID_RIG_OVERLAY = LookKey.gregtech("multiblock/fluid_drilling_rig");
    public static final LookKey LARGE_STEAM_TURBINE_OVERLAY =
            LookKey.gregtech("multiblock/generator/large_steam_turbine");
    public static final LookKey LARGE_GAS_TURBINE_OVERLAY = LookKey.gregtech("multiblock/generator/large_gas_turbine");
    public static final LookKey LARGE_PLASMA_TURBINE_OVERLAY =
            LookKey.gregtech("multiblock/generator/large_plasma_turbine");
    public static final LookKey LARGE_BRONZE_BOILER = LookKey.gregtech("multiblock/generator/large_bronze_boiler");
    public static final LookKey LARGE_STEEL_BOILER = LookKey.gregtech("multiblock/generator/large_steel_boiler");
    public static final LookKey LARGE_TITANIUM_BOILER = LookKey.gregtech("multiblock/generator/large_titanium_boiler");
    public static final LookKey LARGE_TUNGSTENSTEEL_BOILER =
            LookKey.gregtech("multiblock/generator/large_tungstensteel_boiler");
    public static final LookKey FUSION_REACTOR_OVERLAY = LookKey.gregtech("multiblock/fusion_reactor");
    public static final LookKey PROCESSING_ARRAY_OVERLAY = LookKey.gregtech("multiblock/processing_array");
    public static final LookKey ADVANCED_PROCESSING_ARRAY_OVERLAY =
            LookKey.gregtech("multiblock/advanced_processing_array");
    public static final LookKey LARGE_MINER_OVERLAY_BASIC = LookKey.gregtech("multiblock/large_miner_basic");
    public static final LookKey LARGE_MINER_OVERLAY_ADVANCED = LookKey.gregtech("multiblock/large_miner_advanced");
    public static final LookKey LARGE_MINER_OVERLAY_ADVANCED_2 = LookKey.gregtech("multiblock/large_miner_advanced_2");
    public static final LookKey CLEANROOM_OVERLAY = LookKey.gregtech("multiblock/cleanroom");
    public static final LookKey MULTIBLOCK_TANK_OVERLAY = LookKey.gregtech("multiblock/multiblock_tank");
    public static final LookKey CHARCOAL_PILE_OVERLAY = LookKey.gregtech("multiblock/charcoal_pile_igniter");
    public static final LookKey DATA_BANK_OVERLAY = LookKey.gregtech("multiblock/data_bank");
    public static final LookKey RESEARCH_STATION_OVERLAY = LookKey.gregtech("multiblock/research_station");
    public static final LookKey HPCA_OVERLAY = LookKey.gregtech("multiblock/hpca");
    public static final LookKey NETWORK_SWITCH_OVERLAY = LookKey.gregtech("multiblock/network_switch");
    public static final LookKey POWER_SUBSTATION_OVERLAY = LookKey.gregtech("multiblock/power_substation");
    public static final LookKey ALLOY_SMELTER_OVERLAY = LookKey.gregtech("machines/alloy_smelter");
    public static final LookKey FURNACE_OVERLAY = LookKey.gregtech("machines/furnace");
    public static final LookKey ELECTRIC_FURNACE_OVERLAY = LookKey.gregtech("machines/electric_furnace");
    public static final LookKey EXTRACTOR_OVERLAY = LookKey.gregtech("machines/extractor");
    public static final LookKey COMPRESSOR_OVERLAY = LookKey.gregtech("machines/compressor");
    public static final LookKey MACERATOR_OVERLAY = LookKey.gregtech("machines/macerator");
    public static final LookKey PULVERIZER_OVERLAY = LookKey.gregtech("machines/pulverizer");
    public static final LookKey ARC_FURNACE_OVERLAY = LookKey.gregtech("machines/arc_furnace");
    public static final LookKey ASSEMBLER_OVERLAY = LookKey.gregtech("machines/assembler");
    public static final LookKey CIRCUIT_ASSEMBLER_OVERLAY = LookKey.gregtech("machines/circuit_assembler");
    public static final LookKey AUTOCLAVE_OVERLAY = LookKey.gregtech("machines/autoclave");
    public static final LookKey BENDER_OVERLAY = LookKey.gregtech("machines/bender");
    public static final LookKey BREWERY_OVERLAY = LookKey.gregtech("machines/brewery");
    public static final LookKey CANNER_OVERLAY = LookKey.gregtech("machines/canner");
    public static final LookKey CENTRIFUGE_OVERLAY = LookKey.gregtech("machines/centrifuge");
    public static final LookKey CHEMICAL_BATH_OVERLAY = LookKey.gregtech("machines/chemical_bath");
    public static final LookKey CHEMICAL_REACTOR_OVERLAY = LookKey.gregtech("machines/chemical_reactor");
    public static final LookKey CUTTER_OVERLAY = LookKey.gregtech("machines/cutter");
    public static final LookKey DISTILLERY_OVERLAY = LookKey.gregtech("machines/distillery");
    public static final LookKey ELECTROLYZER_OVERLAY = LookKey.gregtech("machines/electrolyzer");
    public static final LookKey ELECTROMAGNETIC_SEPARATOR_OVERLAY =
            LookKey.gregtech("machines/electromagnetic_separator");
    public static final LookKey EXTRUDER_OVERLAY = LookKey.gregtech("machines/extruder");
    public static final LookKey FERMENTER_OVERLAY = LookKey.gregtech("machines/fermenter");
    public static final LookKey FLUID_HEATER_OVERLAY = LookKey.gregtech("machines/fluid_heater");
    public static final LookKey FLUID_SOLIDIFIER_OVERLAY = LookKey.gregtech("machines/fluid_solidifier");
    public static final LookKey FORGE_HAMMER_OVERLAY = LookKey.gregtech("machines/forge_hammer");
    public static final LookKey FORMING_PRESS_OVERLAY = LookKey.gregtech("machines/press");
    public static final LookKey GAS_COLLECTOR_OVERLAY = LookKey.gregtech("machines/gas_collector");
    public static final LookKey LATHE_OVERLAY = LookKey.gregtech("machines/lathe");
    public static final LookKey MIXER_OVERLAY = LookKey.gregtech("machines/mixer");
    public static final LookKey ORE_WASHER_OVERLAY = LookKey.gregtech("machines/ore_washer");
    public static final LookKey PACKER_OVERLAY = LookKey.gregtech("machines/packer");
    public static final LookKey POLARIZER_OVERLAY = LookKey.gregtech("machines/polarizer");
    public static final LookKey LASER_ENGRAVER_OVERLAY = LookKey.gregtech("machines/laser_engraver");
    public static final LookKey ROCK_BREAKER_OVERLAY = LookKey.gregtech("machines/rock_crusher");
    public static final LookKey SIFTER_OVERLAY = LookKey.gregtech("machines/sifter");
    public static final LookKey THERMAL_CENTRIFUGE_OVERLAY = LookKey.gregtech("machines/thermal_centrifuge");
    public static final LookKey WIREMILL_OVERLAY = LookKey.gregtech("machines/wiremill");
    public static final LookKey MASS_FABRICATOR_OVERLAY = LookKey.gregtech("machines/mass_fabricator");
    public static final LookKey REPLICATOR_OVERLAY = LookKey.gregtech("machines/replicator");
    public static final LookKey SCANNER_OVERLAY = LookKey.gregtech("machines/scanner");
    public static final LookKey COMBUSTION_GENERATOR_OVERLAY = LookKey.gregtech("generators/combustion");
    public static final LookKey GAS_TURBINE_OVERLAY = LookKey.gregtech("generators/gas_turbine");
    public static final LookKey STEAM_TURBINE_OVERLAY = LookKey.gregtech("generators/steam_turbine");
    public static final LookKey WORLD_ACCELERATOR_OVERLAY = LookKey.gregtech("machines/world_accelerator");
    public static final LookKey WORLD_ACCELERATOR_TE_OVERLAY = LookKey.gregtech("machines/world_accelerator_te");
    public static final LookKey SCREEN = LookKey.gregtech("overlay/machine/overlay_screen");
    public static final LookKey DISPLAY = LookKey.gregtech("cover/overlay_display");
    public static final LookKey SHUTTER = LookKey.gregtech("cover/overlay_shutter");
    public static final LookKey DETECTOR_ENERGY = LookKey.gregtech("cover/overlay_energy_detector");
    public static final LookKey DETECTOR_ENERGY_ADVANCED = LookKey.gregtech("cover/overlay_energy_detector_advanced");
    public static final LookKey DETECTOR_FLUID = LookKey.gregtech("cover/overlay_fluid_detector");
    public static final LookKey DETECTOR_FLUID_ADVANCED = LookKey.gregtech("cover/overlay_fluid_detector_advanced");
    public static final LookKey DETECTOR_ITEM = LookKey.gregtech("cover/overlay_item_detector");
    public static final LookKey DETECTOR_ITEM_ADVANCED = LookKey.gregtech("cover/overlay_item_detector_advanced");
    public static final LookKey DETECTOR_ACTIVITY = LookKey.gregtech("cover/overlay_activity_detector");
    public static final LookKey DETECTOR_ACTIVITY_ADVANCED =
            LookKey.gregtech("cover/overlay_activity_detector_advanced");
    public static final LookKey DETECTOR_MAINTENANCE = LookKey.gregtech("cover/overlay_maintenance_detector");
    public static final LookKey SOLAR_PANEL = LookKey.gregtech("cover/overlay_solar_panel");
    public static final LookKey INFINITE_WATER = LookKey.gregtech("cover/overlay_infinite_water");
    public static final LookKey FLUID_VOIDING = LookKey.gregtech("cover/overlay_fluid_voiding");
    public static final LookKey ITEM_VOIDING = LookKey.gregtech("cover/overlay_item_voiding");
    public static final LookKey FLUID_VOIDING_ADVANCED = LookKey.gregtech("cover/overlay_fluid_voiding_advanced");
    public static final LookKey ITEM_VOIDING_ADVANCED = LookKey.gregtech("cover/overlay_item_voiding_advanced");
    public static final LookKey ENDER_FLUID_LINK = LookKey.gregtech("cover/overlay_ender_fluid_link");
    public static final LookKey STORAGE = LookKey.gregtech("cover/overlay_storage");
    public static final LookKey PIPE_OUT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_pipe_out");
    public static final LookKey PIPE_IN_OVERLAY = LookKey.gregtech("overlay/machine/overlay_pipe_in");
    public static final LookKey PIPE_4X_OVERLAY = LookKey.gregtech("overlay/machine/overlay_pipe_4x");
    public static final LookKey PIPE_9X_OVERLAY = LookKey.gregtech("overlay/machine/overlay_pipe_9x");
    public static final LookKey FLUID_OUTPUT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_fluid_output");
    public static final LookKey ITEM_OUTPUT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_item_output");
    public static final LookKey FLUID_HATCH_OUTPUT_OVERLAY =
            LookKey.gregtech("overlay/machine/overlay_fluid_hatch_output");
    public static final LookKey FLUID_HATCH_INPUT_OVERLAY =
            LookKey.gregtech("overlay/machine/overlay_fluid_hatch_input");
    public static final LookKey ITEM_HATCH_OUTPUT_OVERLAY =
            LookKey.gregtech("overlay/machine/overlay_item_hatch_output");
    public static final LookKey ITEM_HATCH_INPUT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_item_hatch_input");
    public static final LookKey WATER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_water");
    public static final LookKey BRONZE_FIREBOX = LookKey.gregtech("casings/firebox/overlay/bronze");
    public static final LookKey BRONZE_FIREBOX_ACTIVE = LookKey.gregtech("casings/firebox/overlay/bronze/active");
    public static final LookKey STEEL_FIREBOX = LookKey.gregtech("casings/firebox/overlay/steel");
    public static final LookKey STEEL_FIREBOX_ACTIVE = LookKey.gregtech("casings/firebox/overlay/steel/active");
    public static final LookKey TITANIUM_FIREBOX = LookKey.gregtech("casings/firebox/overlay/titanium");
    public static final LookKey TITANIUM_FIREBOX_ACTIVE = LookKey.gregtech("casings/firebox/overlay/titanium/active");
    public static final LookKey TUNGSTENSTEEL_FIREBOX = LookKey.gregtech("casings/firebox/overlay/tungstensteel");
    public static final LookKey TUNGSTENSTEEL_FIREBOX_ACTIVE =
            LookKey.gregtech("casings/firebox/overlay/tungstensteel/active");
    public static final LookKey COMPUTER_CASING = LookKey.gregtech("casings/computer/computer_casing");
    public static final LookKey ADVANCED_COMPUTER_CASING =
            LookKey.gregtech("casings/computer/advanced_computer_casing");
    public static final LookKey LD_ITEM_PIPE = LookKey.gregtech("pipe/ld_item_pipe");
    public static final LookKey LD_FLUID_PIPE = LookKey.gregtech("pipe/ld_fluid_pipe");
    public static final LookKey ROTOR_HOLDER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_rotor_holder");
    public static final LookKey ADV_PUMP_OVERLAY = LookKey.gregtech("overlay/machine/overlay_adv_pump");
    public static final LookKey FILTER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_filter");
    public static final LookKey HATCH_OVERLAY = LookKey.gregtech("overlay/machine/overlay_hatch");
    public static final LookKey FLUID_FILTER_OVERLAY = LookKey.gregtech("cover/overlay_fluid_filter");
    public static final LookKey ITEM_FILTER_FILTER_OVERLAY = LookKey.gregtech("cover/overlay_item_filter");
    public static final LookKey ORE_DICTIONARY_FILTER_OVERLAY = LookKey.gregtech("cover/overlay_ore_dictionary_filter");
    public static final LookKey SMART_FILTER_FILTER_OVERLAY = LookKey.gregtech("cover/overlay_smart_item_filter");
    public static final LookKey MACHINE_CONTROLLER_OVERLAY = LookKey.gregtech("cover/overlay_controller");
    public static final LookKey ENERGY_OUT = LookKey.gregtech("overlay/machine/overlay_energy_out");
    public static final LookKey ENERGY_IN = LookKey.gregtech("overlay/machine/overlay_energy_in");
    public static final LookKey ENERGY_OUT_MULTI = LookKey.gregtech("overlay/machine/overlay_energy_out_multi");
    public static final LookKey ENERGY_IN_MULTI = LookKey.gregtech("overlay/machine/overlay_energy_in_multi");
    public static final LookKey ENERGY_OUT_HI = LookKey.gregtech("overlay/machine/overlay_energy_out_hi");
    public static final LookKey ENERGY_IN_HI = LookKey.gregtech("overlay/machine/overlay_energy_in_hi");
    public static final LookKey ENERGY_OUT_ULTRA = LookKey.gregtech("overlay/machine/overlay_energy_out_ultra");
    public static final LookKey ENERGY_IN_ULTRA = LookKey.gregtech("overlay/machine/overlay_energy_in_ultra");
    public static final LookKey ENERGY_OUT_MAX = LookKey.gregtech("overlay/machine/overlay_energy_out_max");
    public static final LookKey ENERGY_IN_MAX = LookKey.gregtech("overlay/machine/overlay_energy_in_max");
    public static final LookKey CONVEYOR_OVERLAY = LookKey.gregtech("cover/overlay_conveyor");
    public static final LookKey CONVEYOR_OVERLAY_INVERTED = LookKey.gregtech("cover/overlay_conveyor_inverted");
    public static final LookKey ARM_OVERLAY = LookKey.gregtech("cover/overlay_arm");
    public static final LookKey ARM_OVERLAY_INVERTED = LookKey.gregtech("cover/overlay_arm_inverted");
    public static final LookKey PUMP_OVERLAY = LookKey.gregtech("cover/overlay_pump");
    public static final LookKey PUMP_OVERLAY_INVERTED = LookKey.gregtech("cover/overlay_pump_inverted");
    public static final LookKey AIR_VENT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_air_vent");
    public static final LookKey BLOWER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_blower");
    public static final LookKey BLOWER_ACTIVE_OVERLAY = LookKey.gregtech("overlay/machine/overlay_blower_active");
    public static final LookKey INFINITE_EMITTER_FACE = LookKey.gregtech("overlay/machine/overlay_energy_emitter");
    public static final LookKey STEAM_VENT_OVERLAY = LookKey.gregtech("overlay/machine/overlay_steam_vent");
    public static final LookKey QUANTUM_TANK_OVERLAY = LookKey.gregtech("overlay/machine/overlay_qtank");
    public static final LookKey QUANTUM_CHEST_OVERLAY = LookKey.gregtech("overlay/machine/overlay_qchest");
    public static final LookKey CREATIVE_CONTAINER_OVERLAY =
            LookKey.gregtech("overlay/machine/overlay_creativecontainer");
    public static final LookKey BUFFER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_buffer");
    public static final LookKey MAINTENANCE_OVERLAY = LookKey.gregtech("overlay/machine/overlay_maintenance");
    public static final LookKey MAINTENANCE_OVERLAY_TAPED =
            LookKey.gregtech("overlay/machine/overlay_maintenance_taped");
    public static final LookKey MAINTENANCE_OVERLAY_CONFIGURABLE =
            LookKey.gregtech("overlay/machine/overlay_maintenance_configurable");
    public static final LookKey MAINTENANCE_OVERLAY_FULL_AUTO =
            LookKey.gregtech("overlay/machine/overlay_maintenance_full_auto");
    public static final LookKey MAINTENANCE_OVERLAY_CLEANING =
            LookKey.gregtech("overlay/machine/overlay_maintenance_cleaning");
    public static final LookKey MUFFLER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_muffler");
    public static final LookKey STEAM_MINER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_steam_miner");
    public static final LookKey CHUNK_MINER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_chunk_miner");
    public static final LookKey BLANK_SCREEN = LookKey.gregtech("overlay/machine/overlay_blank_screen");
    public static final LookKey DATA_ACCESS_HATCH = LookKey.gregtech("overlay/machine/overlay_data_hatch");
    public static final LookKey CREATIVE_DATA_ACCESS_HATCH =
            LookKey.gregtech("overlay/machine/overlay_data_hatch_creative");
    public static final LookKey OPTICAL_DATA_ACCESS_HATCH =
            LookKey.gregtech("overlay/machine/overlay_data_hatch_optical");
    public static final LookKey LASER_SOURCE = LookKey.gregtech("overlay/machine/overlay_laser_source");
    public static final LookKey LASER_TARGET = LookKey.gregtech("overlay/machine/overlay_laser_target");
    public static final LookKey OBJECT_HOLDER_OVERLAY = LookKey.gregtech("overlay/machine/overlay_object_holder");
    public static final LookKey OBJECT_HOLDER_ACTIVE_OVERLAY =
            LookKey.gregtech("overlay/machine/overlay_object_holder_active");
    public static final LookKey HPCA_ACTIVE_COOLER_OVERLAY = LookKey.gregtech("overlay/machine/hpca/active_cooler");
    public static final LookKey HPCA_ACTIVE_COOLER_ACTIVE_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/active_cooler_active");
    public static final LookKey HPCA_BRIDGE_OVERLAY = LookKey.gregtech("overlay/machine/hpca/bridge");
    public static final LookKey HPCA_BRIDGE_ACTIVE_OVERLAY = LookKey.gregtech("overlay/machine/hpca/bridge_active");
    public static final LookKey HPCA_COMPUTATION_OVERLAY = LookKey.gregtech("overlay/machine/hpca/computation");
    public static final LookKey HPCA_COMPUTATION_ACTIVE_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/computation_active");
    public static final LookKey HPCA_ADVANCED_COMPUTATION_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/computation_advanced");
    public static final LookKey HPCA_ADVANCED_COMPUTATION_ACTIVE_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/computation_advanced_active");
    public static final LookKey HPCA_DAMAGED_OVERLAY = LookKey.gregtech("overlay/machine/hpca/damaged");
    public static final LookKey HPCA_DAMAGED_ACTIVE_OVERLAY = LookKey.gregtech("overlay/machine/hpca/damaged_active");
    public static final LookKey HPCA_ADVANCED_DAMAGED_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/damaged_advanced");
    public static final LookKey HPCA_ADVANCED_DAMAGED_ACTIVE_OVERLAY =
            LookKey.gregtech("overlay/machine/hpca/damaged_advanced_active");
    public static final LookKey HPCA_EMPTY_OVERLAY = LookKey.gregtech("overlay/machine/hpca/empty");
    public static final LookKey HPCA_HEAT_SINK_OVERLAY = LookKey.gregtech("overlay/machine/hpca/heat_sink");
    public static final LookKey ALARM_OVERLAY = LookKey.gregtech("overlay/machine/overlay_alarm");
    public static final LookKey ALARM_OVERLAY_ACTIVE = LookKey.gregtech("overlay/machine/overlay_alarm_active");
    public static final LookKey TAPED_OVERLAY = LookKey.gregtech("overlay/machine/overlay_ducttape");
    public static final LookKey COVER_INTERFACE_FLUID = LookKey.gregtech("cover/cover_interface_fluid");
    public static final LookKey COVER_INTERFACE_FLUID_GLASS = LookKey.gregtech("cover/cover_interface_fluid_glass");
    public static final LookKey COVER_INTERFACE_ITEM = LookKey.gregtech("cover/cover_interface_item");
    public static final LookKey COVER_INTERFACE_ENERGY = LookKey.gregtech("cover/cover_interface_energy");
    public static final LookKey COVER_INTERFACE_MACHINE_ON = LookKey.gregtech("cover/cover_interface_machine_on");
    public static final LookKey COVER_INTERFACE_MACHINE_OFF = LookKey.gregtech("cover/cover_interface_machine_off");
    public static final LookKey COVER_INTERFACE_PROXY = LookKey.gregtech("cover/cover_interface_proxy");
    public static final LookKey COVER_INTERFACE_WIRELESS = LookKey.gregtech("cover/cover_interface_wireless");
    public static final LookKey CONVERTER_FE_OUT = LookKey.gregtech("overlay/converter/converter_fe_out");
    public static final LookKey CONVERTER_FE_IN = LookKey.gregtech("overlay/converter/converter_fe_in");
    public static final LookKey ME_OUTPUT_HATCH = LookKey.gregtech("overlay/appeng/me_output_hatch");
    public static final LookKey ME_OUTPUT_HATCH_ACTIVE = LookKey.gregtech("overlay/appeng/me_output_hatch_active");
    public static final LookKey ME_INPUT_HATCH = LookKey.gregtech("overlay/appeng/me_input_hatch");
    public static final LookKey ME_INPUT_HATCH_ACTIVE = LookKey.gregtech("overlay/appeng/me_input_hatch_active");
    public static final LookKey ME_OUTPUT_BUS = LookKey.gregtech("overlay/appeng/me_output_bus");
    public static final LookKey ME_OUTPUT_BUS_ACTIVE = LookKey.gregtech("overlay/appeng/me_output_bus_active");
    public static final LookKey ME_INPUT_BUS = LookKey.gregtech("overlay/appeng/me_input_bus");
    public static final LookKey ME_INPUT_BUS_ACTIVE = LookKey.gregtech("overlay/appeng/me_input_bus_active");

    /** The casing of each voltage tier, by tier. */
    public static final List<LookKey> VOLTAGE_CASINGS = voltageCasings();

    /**
     * The frame and front glass of a quantum chest or tank not joined to a quantum network, by tier: shapes, not cube
     * renderers, described on the client by {@code ShapeLooks}. Drawn toward the storage's front.
     */
    public static final List<LookKey> QUANTUM_STORAGE_FRAMES = quantumStorageFrames();
    /** The frame and front glass of a quantum chest or tank joined to a quantum network. */
    public static final LookKey QUANTUM_STORAGE_FRAME_CONNECTED =
            LookKey.gregtech("shapes/quantum_storage/frame_connected");
    /** The lava a working primitive blast furnace shows behind it. Drawn toward the furnace's front. */
    public static final LookKey PRIMITIVE_BLAST_FURNACE_LAVA = LookKey.gregtech("shapes/primitive_blast_furnace/lava");

    /** The faces of a wooden crate. */
    public static final LookKey WOODEN_CRATE = LookKey.gregtech("shapes/storage/wooden_crate");
    /** The faces of a metal crate, tinted by its material. */
    public static final LookKey METAL_CRATE = LookKey.gregtech("shapes/storage/metal_crate");
    /** The top, sides and bottom of a wooden drum. */
    public static final LookKey WOODEN_DRUM = LookKey.gregtech("shapes/storage/wooden_drum");
    /** The top, sides and bottom of a metal drum, tinted by its material. */
    public static final LookKey DRUM = LookKey.gregtech("shapes/storage/drum");

    private Looks() {}

    private static List<LookKey> quantumStorageFrames() {
        List<LookKey> frames = new ArrayList<>(GTValues.VN.length);
        for (String voltage : GTValues.VN) {
            frames.add(LookKey.gregtech("shapes/quantum_storage/frame/" + voltage.toLowerCase(Locale.ROOT)));
        }
        return List.copyOf(frames);
    }

    private static List<LookKey> voltageCasings() {
        List<LookKey> casings = new ArrayList<>(GTValues.VN.length);
        for (String voltage : GTValues.VN) {
            casings.add(LookKey.gregtech("casings/voltage/" + voltage.toLowerCase(Locale.ROOT)));
        }
        return List.copyOf(casings);
    }
}
