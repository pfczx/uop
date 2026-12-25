package com.platform.uop.admin.dto;

import com.platform.uop.users.enums.UserRole;
import jakarta.validation.constraints.NotNull;

public record ChangeRoleRequest(

    @NotNull UserRole role

) {
}