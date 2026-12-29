/**
 * SPDX-FileCopyrightText: (c) 2026 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.learn;

import com.liferay.client.extension.util.spring.boot3.BaseRestController;
import com.liferay.learn.service.PublicProfileService;
import com.liferay.portal.kernel.util.GetterUtil;

import java.util.Map;

import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Caleb Hall
 */
@RequestMapping("/learn")
@RestController
public class PublicProfileRestController extends BaseRestController {

	@GetMapping("/my-public-profile")
	public ResponseEntity<String> getMyPublicProfile(
		@AuthenticationPrincipal Jwt jwt) {

		if (!_publicProfileEnabled) {
			return new ResponseEntity<>(HttpStatus.NOT_FOUND);
		}

		if (jwt == null) {
			return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
		}

		JSONObject jsonObject = _publicProfileService.getSettingsJSONObject(
			_getUserId(jwt));

		return new ResponseEntity<>(jsonObject.toString(), HttpStatus.OK);
	}

	@GetMapping("/public-profiles/{externalReferenceCode}")
	public ResponseEntity<String> getPublicProfile(
		@AuthenticationPrincipal Jwt jwt,
		@PathVariable String externalReferenceCode) {

		if (!_publicProfileEnabled) {
			return new ResponseEntity<>(HttpStatus.NOT_FOUND);
		}

		JSONObject jsonObject =
			_publicProfileService.fetchPublicProfileJSONObject(
				externalReferenceCode, _getUserId(jwt));

		if (jsonObject == null) {
			return new ResponseEntity<>(HttpStatus.NOT_FOUND);
		}

		return new ResponseEntity<>(jsonObject.toString(), HttpStatus.OK);
	}

	@PutMapping("/my-public-profile")
	public ResponseEntity<String> putMyPublicProfile(
		@AuthenticationPrincipal Jwt jwt, @RequestBody String json) {

		if (!_publicProfileEnabled) {
			return new ResponseEntity<>(HttpStatus.NOT_FOUND);
		}

		if (jwt == null) {
			return new ResponseEntity<>(HttpStatus.UNAUTHORIZED);
		}

		JSONObject jsonObject = _publicProfileService.updateSettings(
			new JSONObject(json), _getUserId(jwt));

		return new ResponseEntity<>(jsonObject.toString(), HttpStatus.OK);
	}

	private long _getUserId(Jwt jwt) {
		if (jwt == null) {
			return 0;
		}

		Map<String, Object> claims = jwt.getClaims();

		return GetterUtil.getLong(claims.get("sub"));
	}

	@Value("${liferay.learn.public.profile.enabled:false}")
	private boolean _publicProfileEnabled;

	@Autowired
	private PublicProfileService _publicProfileService;

}
