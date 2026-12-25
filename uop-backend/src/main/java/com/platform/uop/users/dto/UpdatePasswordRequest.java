package com.platform.uop.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdatePasswordRequest(

    @NotBlank @Size(min = 8, max = 100) String newPassword,
    @NotBlank String oldPassword

) {

}
