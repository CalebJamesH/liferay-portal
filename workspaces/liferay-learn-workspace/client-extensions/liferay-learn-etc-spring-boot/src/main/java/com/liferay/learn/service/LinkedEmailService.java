/**
 * SPDX-FileCopyrightText: (c) 2026 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.learn.service;

import com.liferay.client.extension.util.spring.boot3.client.LiferayOAuth2AccessTokenManager;
import com.liferay.client.extension.util.spring.boot3.service.BaseService;
import com.liferay.petra.string.StringBundler;
import com.liferay.portal.kernel.util.StringUtil;
import com.liferay.portal.kernel.util.Validator;

import java.net.URI;

import java.nio.charset.StandardCharsets;

import java.security.MessageDigest;
import java.security.SecureRandom;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * @author Gianmarco Brunialti Masera
 */
@Component
public class LinkedEmailService extends BaseService {

	public void deleteLinkedEmail(long linkedEmailId, long userId)
		throws LinkedEmailException {

		JSONArray jsonArray = getLinkedEmailsJSONArray(userId);

		for (int i = 0; i < jsonArray.length(); i++) {
			JSONObject jsonObject = jsonArray.getJSONObject(i);

			if (jsonObject.getLong("id") == linkedEmailId) {
				_delete("/o/c/p2s3linkedemails/" + linkedEmailId);

				return;
			}
		}

		throw new LinkedEmailException(HttpStatus.NOT_FOUND, "not-found");
	}

	public String getEmailAddress(long userId) {
		return new JSONObject(
			get(
				_getAuthorization(),
				UriComponentsBuilder.fromPath(
					"/o/headless-admin-user/v1.0/user-accounts/" + userId
				).queryParam(
					"fields", "emailAddress"
				).build(
				).toUri())
		).getString(
			"emailAddress"
		);
	}

	public JSONArray getLinkedEmailsJSONArray(long userId) {
		return _getItemsJSONArray(
			"id,emailAddress",
			"r_lUserToP2S3LinkedEmails_userId eq '" + userId + "'",
			"/o/c/p2s3linkedemails");
	}

	// The number of attempts and codes must be counted one request at a time.
	// Otherwise, parallel requests could get around the limits.

	public synchronized void sendCode(String emailAddress, long userId)
		throws LinkedEmailException {

		emailAddress = _normalize(emailAddress);

		_validate(emailAddress, userId);

		_deleteOldCodes();

		JSONArray jsonArray = _getItemsJSONArray(
			"id",
			StringBundler.concat(
				"learnerUserId eq ", userId, " or emailAddress eq '",
				_escape(emailAddress), "'"),
			"/o/c/p2s3linkedemailcodes");

		if (jsonArray.length() >= _MAX_CODES_PER_HOUR) {
			throw new LinkedEmailException(
				HttpStatus.TOO_MANY_REQUESTS, "too-many-codes");
		}

		post(
			_getAuthorization(),
			new JSONObject(
			).put(
				"attempts", 0
			).put(
				"code", String.format("%06d", _secureRandom.nextInt(1000000))
			).put(
				"emailAddress", emailAddress
			).put(
				"learnerUserId", userId
			).toString(),
			_toURI("/o/c/p2s3linkedemailcodes"));
	}

	public synchronized void verifyCode(
			String code, String emailAddress, long userId)
		throws LinkedEmailException {

		emailAddress = _normalize(emailAddress);

		_validate(emailAddress, userId);

		JSONObject codeJSONObject = _getLatestCodeJSONObject(
			emailAddress, userId);

		if ((codeJSONObject == null) ||
			_isOlderThan(Duration.ofMinutes(15), codeJSONObject)) {

			throw new LinkedEmailException(
				HttpStatus.BAD_REQUEST, "code-expired");
		}

		int attempts = codeJSONObject.getInt("attempts");

		if (attempts >= _MAX_ATTEMPTS) {
			throw new LinkedEmailException(
				HttpStatus.TOO_MANY_REQUESTS, "too-many-attempts");
		}

		String path =
			"/o/c/p2s3linkedemailcodes/" + codeJSONObject.getLong("id");

		patch(
			_getAuthorization(),
			new JSONObject(
			).put(
				"attempts", attempts + 1
			).toString(),
			_toURI(path));

		if (!_equals(code, codeJSONObject.getString("code"))) {
			throw new LinkedEmailException(
				HttpStatus.BAD_REQUEST, "code-wrong");
		}

		// Only someone who owns the address can learn that it is linked to
		// another account

		JSONArray jsonArray = _getItemsJSONArray(
			"id", "emailAddress eq '" + _escape(emailAddress) + "'",
			"/o/c/p2s3linkedemails");

		if (!jsonArray.isEmpty()) {
			throw new LinkedEmailException(
				HttpStatus.CONFLICT, "linked-to-another-account");
		}

		post(
			_getAuthorization(),
			new JSONObject(
			).put(
				"emailAddress", emailAddress
			).put(
				"r_lUserToP2S3LinkedEmails_userId", userId
			).toString(),
			_toURI("/o/c/p2s3linkedemails"));

		_delete(path);
	}

	public static class LinkedEmailException extends Exception {

		public LinkedEmailException(HttpStatus httpStatus, String key) {
			super(key);

			_httpStatus = httpStatus;
		}

		public HttpStatus getHttpStatus() {
			return _httpStatus;
		}

		private final HttpStatus _httpStatus;

	}

	private void _delete(String path) {
		delete(_getAuthorization(), "", _toURI(path));
	}

	private void _deleteOldCodes() {
		Instant instant = Instant.now(
		).minus(
			Duration.ofHours(1)
		).truncatedTo(
			ChronoUnit.SECONDS
		);

		JSONArray jsonArray = _getItemsJSONArray(
			"id", "dateCreated lt " + instant, "/o/c/p2s3linkedemailcodes");

		for (int i = 0; i < jsonArray.length(); i++) {
			JSONObject jsonObject = jsonArray.getJSONObject(i);

			_delete("/o/c/p2s3linkedemailcodes/" + jsonObject.getLong("id"));
		}
	}

	private boolean _equals(String string1, String string2) {
		if (string1 == null) {
			return false;
		}

		string1 = string1.trim();

		return MessageDigest.isEqual(
			string1.getBytes(StandardCharsets.UTF_8),
			string2.getBytes(StandardCharsets.UTF_8));
	}

	private String _escape(String value) {
		return StringUtil.replace(value, '\'', "''");
	}

	private String _getAuthorization() {
		return _liferayOAuth2AccessTokenManager.getAuthorization(
			"liferay-learn-etc-spring-boot-oahs");
	}

	private JSONArray _getItemsJSONArray(
		String fields, String filter, String path) {

		return new JSONObject(
			get(
				_getAuthorization(),
				UriComponentsBuilder.fromPath(
					path
				).queryParam(
					"fields", "{fields}"
				).queryParam(
					"filter", "{filter}"
				).queryParam(
					"pageSize", "500"
				).encode(
				).buildAndExpand(
					fields, filter
				).toUri())
		).getJSONArray(
			"items"
		);
	}

	private JSONObject _getLatestCodeJSONObject(
		String emailAddress, long userId) {

		JSONArray jsonArray = _getItemsJSONArray(
			"attempts,code,dateCreated,id",
			StringBundler.concat(
				"learnerUserId eq ", userId, " and emailAddress eq '",
				_escape(emailAddress), "'"),
			"/o/c/p2s3linkedemailcodes");

		JSONObject latestJSONObject = null;

		for (int i = 0; i < jsonArray.length(); i++) {
			JSONObject jsonObject = jsonArray.getJSONObject(i);

			if ((latestJSONObject == null) ||
				(jsonObject.getLong("id") > latestJSONObject.getLong("id"))) {

				latestJSONObject = jsonObject;
			}
		}

		return latestJSONObject;
	}

	private boolean _isOlderThan(Duration duration, JSONObject jsonObject) {
		Instant instant = Instant.parse(jsonObject.getString("dateCreated"));

		return instant.plus(
			duration
		).isBefore(
			Instant.now()
		);
	}

	private String _normalize(String emailAddress) {
		if (emailAddress == null) {
			return "";
		}

		return StringUtil.toLowerCase(emailAddress.trim());
	}

	private URI _toURI(String path) {
		return UriComponentsBuilder.fromPath(
			path
		).build(
		).toUri();
	}

	private void _validate(String emailAddress, long userId)
		throws LinkedEmailException {

		if ((emailAddress.length() > 254) ||
			!Validator.isEmailAddress(emailAddress)) {

			throw new LinkedEmailException(
				HttpStatus.BAD_REQUEST, "email-invalid");
		}

		List<String> emailAddresses = new ArrayList<>();

		emailAddresses.add(_normalize(getEmailAddress(userId)));

		JSONArray jsonArray = getLinkedEmailsJSONArray(userId);

		for (int i = 0; i < jsonArray.length(); i++) {
			JSONObject jsonObject = jsonArray.getJSONObject(i);

			emailAddresses.add(
				_normalize(jsonObject.getString("emailAddress")));
		}

		if (emailAddresses.contains(emailAddress)) {
			throw new LinkedEmailException(
				HttpStatus.CONFLICT, "already-linked");
		}

		if (jsonArray.length() >= _MAX_LINKED_EMAILS) {
			throw new LinkedEmailException(
				HttpStatus.CONFLICT, "too-many-emails");
		}
	}

	private static final int _MAX_ATTEMPTS = 5;

	private static final int _MAX_CODES_PER_HOUR = 5;

	private static final int _MAX_LINKED_EMAILS = 5;

	@Autowired
	private LiferayOAuth2AccessTokenManager _liferayOAuth2AccessTokenManager;

	private final SecureRandom _secureRandom = new SecureRandom();

}
