package com.example.gtaddon;

/** What moving fixtures draw by: a time in ticks and a colour. A test sets them; nothing else does. */
public final class FixtureClock {

    public static long ticks;

    /** How often the throwing machine's drawing has been called. A test reads it. */
    public static int thrown;

    /** The item colour of the block whose colour can be changed. */
    public static int colour = 0xFFFFFF;

    private FixtureClock() {}
}
