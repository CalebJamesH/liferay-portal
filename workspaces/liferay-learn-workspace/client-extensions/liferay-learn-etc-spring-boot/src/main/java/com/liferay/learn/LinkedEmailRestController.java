/**
 * SPDX-FileCopyrightText: (c) 2026 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.learn;

import com.liferay.client.extension.util.spring.boot3.BaseRestController;
import com.liferay.learn.service.LinkedEmailService;
import com.liferay.portal.kernel.util.GetterUtil;

import java.util.Collections;

import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author Gianmarco Brunialti Masera
 */
@RequestMapping("/linked-emails")
@RestController
public class LinkedEmailRestController extends BaseRestController {

	@DeleteMapping("/{linkedEmailId}")
	public ResponseEntity<Object> deleteLinkedEmail(
			@AuthenticationPrincipal Jwt jwt, @PathVariable long linkedEmailId)
		throws Exception {

		_linkedEmailService.deleteLinkedEmail(linkedEmailId, _getUserId(jwt));

		return getLinkedEmails(jwt);
	}

	@GetMapping
	public ResponseEntity<Object> getLinkedEmails(
		@AuthenticationPrincipal Jwt jwt) {

		return ResponseEntity.ok(
			_linkedEmailService.getLinkedEmailsJSONArray(
				_getUserId(jwt)
			).toList());
	}

	@ExceptionHandler(LinkedEmailService.LinkedEmailException.class)
	public ResponseEntity<Object> handleLinkedEmailException(
		LinkedEmailService.LinkedEmailException linkedEmailException) {

		return ResponseEntity.status(
			linkedEmailException.getHttpStatus()
		).body(
			Collections.singletonMap("error", linkedEmailException.getMessage())
		);
	}

	@PostMapping("/codes")
	public ResponseEntity<Object> postCode(
			@AuthenticationPrincipal Jwt jwt, @RequestBody String json)
		throws Exception {

		JSONObject jsonObject = new JSONObject(json);

		_linkedEmailService.sendCode(
			jsonObject.optString("emailAddress"), _getUserId(jwt));

		return ResponseEntity.ok(Collections.emptyMap());
	}

	@PostMapping
	public ResponseEntity<Object> postLinkedEmail(
			@AuthenticationPrincipal Jwt jwt, @RequestBody String json)
		throws Exception {

		JSONObject jsonObject = new JSONObject(json);

		_linkedEmailService.verifyCode(
			jsonObject.optString("code"), jsonObject.optString("emailAddress"),
			_getUserId(jwt));

		return getLinkedEmails(jwt);
	}

	private long _getUserId(Jwt jwt) {
		return GetterUtil.getLong(
			jwt.getClaims(
			).get(
				"sub"
			));
	}

	@Autowired
	private LinkedEmailService _linkedEmailService;

}
