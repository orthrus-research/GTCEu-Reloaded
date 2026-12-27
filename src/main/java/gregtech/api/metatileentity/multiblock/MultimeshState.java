package gregtech.api.metatileentity.multiblock;

/** What a formed machine does, as its model shows it. */
public enum MultimeshState {

    /** No work has begun. */
    IDLE,
    /** Its work advances. */
    ACTIVE,
    /** Its work has begun and is held up for another reason than its owner's switch. */
    PAUSED
}
