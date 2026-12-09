package dev.stararchive.api.domain;

import java.util.List;

public enum FortuneType {
    DAILY(Role.TODAY),
    NEW_YEAR_2027(Role.YEAR_THEME, Role.OPPORTUNITY, Role.ACTION_DIRECTION),
    LIFE_OVERVIEW(Role.PAST, Role.PRESENT, Role.RECURRING_PATTERN, Role.PERSONAL_STRENGTH, Role.FUTURE_DIRECTION);

    private final List<Role> roles;

    FortuneType(Role... roles) {
        this.roles = List.of(roles);
    }

    public List<Role> roles() {
        return roles;
    }

    public enum Role {
        TODAY, YEAR_THEME, OPPORTUNITY, ACTION_DIRECTION, PAST, PRESENT, RECURRING_PATTERN,
        PERSONAL_STRENGTH, FUTURE_DIRECTION
    }
}
