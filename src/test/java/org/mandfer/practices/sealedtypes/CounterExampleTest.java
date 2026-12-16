package org.mandfer.practices.sealedtypes;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;


public class CounterExampleTest {

    sealed interface DoorState permits DoorState.Open, DoorState.Closed {
        record Open(long angle) implements DoorState {}
        record Closed(long angle) implements DoorState {
            Closed(){
                this(0);
            }
        }
    }

    enum EDoorState {OPEN, CLOSED}

    enum AngledEDoorState {
        OPEN(90),
        CLOSED(0);

        private final int angle;

        AngledEDoorState(int angle) {      // enum constructors are implicitly private
            this.angle = angle;
        }

        int angle() {
            return angle;
        }
    }


    @Test
    void exercise_door_states(){
        DoorState openState = new DoorState.Open(10);
        String result = switch (openState){
            case DoorState.Open s -> "open:"+s.angle;
            case DoorState.Closed s -> "closed:"+s.angle;
        };
        assertEquals("open:10", result);

        EDoorState eOpenState = EDoorState.OPEN;
        String eResult = switch (eOpenState){
            case OPEN -> "eOpen";
            case CLOSED -> "eClose";
        };
        assertEquals("eOpen", eResult);

        AngledEDoorState angledEDoorState = AngledEDoorState.OPEN;
        String angledResult = switch (angledEDoorState){
            case OPEN -> "open at " + angledEDoorState.angle();
            case CLOSED -> "closed";
        };
        assertEquals("open at 90", angledResult);
    }
}
