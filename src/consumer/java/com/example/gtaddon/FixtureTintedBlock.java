package com.example.gtaddon;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;

/** A full cube for facades: what differs about its items is set up on the client ({@link FixtureClient}). */
public class FixtureTintedBlock extends Block {

    public FixtureTintedBlock() {
        super(Material.ROCK);
    }
}
