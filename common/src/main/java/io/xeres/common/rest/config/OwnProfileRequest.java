/*
 * Copyright (c) 2019-2026 by David Gerber - https://zapek.com
 *
 * This file is part of Xeres.
 *
 * Xeres is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Xeres is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Xeres.  If not, see <http://www.gnu.org/licenses/>.
 */

package io.xeres.common.rest.config;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import static io.xeres.common.dto.profile.ProfileConstants.*;

public record OwnProfileRequest(
		@NotNull
		@Size(min = NAME_LENGTH_MIN, max = NAME_LENGTH_MAX, message = "profile must be between " + NAME_LENGTH_MIN + " and " + NAME_LENGTH_MAX + " characters.")
		@Schema(example = "SuperCoolNickname")
		String name,

		@Size(max = PASSWORD_HINT_LENGTH_MAX, message = "hint must not be bigger than " + PASSWORD_HINT_LENGTH_MAX + " characters.")
		@Schema(example = "The usual")
		String passwordHint
)
{
}
