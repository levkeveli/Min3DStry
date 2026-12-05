package port.input;

/** One frame of in-game flight or turret input after modal and modifier routing. */
public record PilotCommand(float directionX, float directionY, LinkedWorldCamera.WorldPoint target,
                           boolean fire, boolean boost) {
    public static final PilotCommand IDLE = new PilotCommand(0, 0, null, false, false);
}
