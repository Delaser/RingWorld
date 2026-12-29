package dev.ringworld.client.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MenuReturnTest {
    @Test void onlyAnOptionsDetourExpiresAndCannotExpireALaterFlight() {
        var clock = new MenuReturn();
        long t = Long.MAX_VALUE - 100;
        assertFalse(clock.expired(t));
        clock.pause(t);
        assertFalse(clock.expired(t + 19_999_999_999L));
        assertTrue(clock.expired(t + 20_000_000_000L));
        clock.clear();
        assertFalse(clock.expired(t + 21_000_000_000L));
        clock.pause(t + 22_000_000_000L);
        assertFalse(clock.expired(t + 23_000_000_000L));
    }

    @Test void focusFollowsTheCurrentInputAndClearsOverUtilityButtons() {
        assertTrue(MenuReturn.selected(true, true, false));
        assertFalse(MenuReturn.selected(true, false, true));
        assertFalse(MenuReturn.selected(false, true, false));
        assertTrue(MenuReturn.selected(false, false, true));
        assertFalse(MenuReturn.selected(false, false, false));
    }
}
