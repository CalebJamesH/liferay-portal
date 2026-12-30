/**
 * SPDX-FileCopyrightText: (c) 2026 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.learn.service;

import com.liferay.client.extension.util.spring.boot3.client.LiferayOAuth2AccessTokenManager;
import com.liferay.client.extension.util.spring.boot3.service.BaseService;
import com.liferay.petra.function.transform.TransformUtil;
import com.liferay.petra.string.StringBundler;
import com.liferay.portal.kernel.util.StringUtil;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * @author Caleb Hall
 */
@Component
public class ExamResultService extends BaseService {

	public JSONArray getPassedExamResultsJSONArray(long userId) {
		return new JSONObject(
			get(
				_liferayOAuth2AccessTokenManager.getAuthorization(
					"liferay-learn-etc-spring-boot-oahs"),
				UriComponentsBuilder.fromPath(
					"/o/c/p2s3examresults"
				).queryParam(
					"fields",
					"date,emailAddress,firstName,id,lastName,result,testName"
				).queryParam(
					"filter", "{filter}"
				).queryParam(
					"pageSize", "500"
				).encode(
				).buildAndExpand(
					StringBundler.concat(
						"emailAddress in (", _getEmailAddresses(userId),
						") and result eq 'pass'")
				).toUri())
		).getJSONArray(
			"items"
		);
	}

	private String _getEmailAddresses(long userId) {
		List<String> emailAddresses = new ArrayList<>();

		emailAddresses.add(_linkedEmailService.getEmailAddress(userId));

		try {
			JSONArray jsonArray = _linkedEmailService.getLinkedEmailsJSONArray(
				userId);

			for (int i = 0; i < jsonArray.length(); i++) {
				JSONObject jsonObject = jsonArray.getJSONObject(i);

				emailAddresses.add(jsonObject.getString("emailAddress"));
			}
		}
		catch (Exception exception) {
			_log.error(
				"Unable to get the linked emails of user " + userId, exception);
		}

		return StringUtil.merge(
			TransformUtil.transform(
				emailAddresses,
				emailAddress ->
					"'" + StringUtil.replace(emailAddress, '\'', "''") + "'"),
			", ");
	}

	private static final Log _log = LogFactory.getLog(ExamResultService.class);

	@Autowired
	private LiferayOAuth2AccessTokenManager _liferayOAuth2AccessTokenManager;

	@Autowired
	private LinkedEmailService _linkedEmailService;

}
