package com.wiggleplay.app.games.fishing.logic;

/** The six lures and what they ask of the child. */
public enum Lure {
    /** Worm and bobber: tiny twitches. */
    WORM("Worm and bobber", Action.WIGGLE),
    /** Grub jig: lift and drop. */
    JIG("Grub jig", Action.WIGGLE),
    /** Paddle-tail: slow crank. */
    PADDLE("Paddle-tail", Action.CRANK),
    /** Hard plug: slow crank. */
    PLUG("Hard plug", Action.CRANK),
    /** Spoon: wiggle. */
    SPOON("Spoon", Action.WIGGLE),
    /** Popper: sharp jerks. */
    POPPER("Popper", Action.WIGGLE);

    /** How the child works the lure. */
    public enum Action { WIGGLE, CRANK }

    /** Display name. */
    public final String label;
    /** The gesture that rewards this lure. */
    public final Action action;

    Lure(String label, Action action) {
        this.label = label;
        this.action = action;
    }
}
