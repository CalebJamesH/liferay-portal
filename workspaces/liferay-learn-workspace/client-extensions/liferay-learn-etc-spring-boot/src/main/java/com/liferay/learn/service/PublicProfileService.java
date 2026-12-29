/**
 * SPDX-FileCopyrightText: (c) 2026 Liferay, Inc. https://liferay.com
 * SPDX-License-Identifier: LGPL-2.1-or-later OR LicenseRef-Liferay-DXP-EULA-2.0.0-2023-06
 */

package com.liferay.learn.service;

import com.liferay.client.extension.util.spring.boot3.client.LiferayOAuth2AccessTokenManager;
import com.liferay.client.extension.util.spring.boot3.service.BaseService;
import com.liferay.petra.string.StringBundler;
import com.liferay.portal.kernel.util.StringUtil;

import java.time.LocalDate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import org.json.JSONArray;
import org.json.JSONObject;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * @author Caleb Hall
 */
@Component
public class PublicProfileService extends BaseService {

	public JSONObject fetchPublicProfileJSONObject(
		String externalReferenceCode, long userId) {
		JSONObject settingsJSONObject = _fetchSettingsJSONObject(
			StringBundler.concat(
				"externalReferenceCode eq '",
				StringUtil.replace(externalReferenceCode, '\'', "''"), "'"));

		if (settingsJSONObject == null) {
			return null;
		}

		long learnerUserId = settingsJSONObject.getLong(
			"r_lUserToP2S3PublicProfiles_userId");
		boolean visible = settingsJSONObject.getBoolean("visible");

		if (!visible && (learnerUserId != userId)) {
			return null;
		}

		boolean showBadges = false;
		boolean showCertifications = false;
		boolean showCompletedCourses = false;
		boolean showCompletedLearningPaths = false;
		boolean showEmailAddress = false;

		if (visible) {
			showBadges = settingsJSONObject.getBoolean("showBadges");
			showCertifications = settingsJSONObject.getBoolean(
				"showCertifications");
			showCompletedCourses = settingsJSONObject.getBoolean(
				"showCompletedCourses");
			showCompletedLearningPaths = settingsJSONObject.getBoolean(
				"showCompletedLearningPaths");
			showEmailAddress = settingsJSONObject.getBoolean(
				"showEmailAddress");
		}

		boolean loadCompletedCourses = false;

		if (showCompletedCourses || showCompletedLearningPaths) {
			loadCompletedCourses = true;
		}

		boolean loadBadges = false;

		if (loadCompletedCourses || showBadges) {
			loadBadges = true;
		}

		CompletableFuture<JSONObject> userAccountCompletableFuture =
			_supplyAsync(
				true,
				() -> _getJSONObject(
					"emailAddress,image,jobTitle,name",
					"/o/headless-admin-user/v1.0/user-accounts/" +
						learnerUserId));
		CompletableFuture<JSONArray> certificationsCompletableFuture =
			_supplyAsync(
				showCertifications,
				() -> _getCertificationsJSONArray(learnerUserId));
		CompletableFuture<Map<String, JSONObject>> coursesCompletableFuture =
			_supplyAsync(loadBadges, this::_getCourseJSONObjects);
		CompletableFuture<List<JSONObject>> badgesCompletableFuture =
			_supplyAsync(loadBadges, this::_getBadgeJSONObjects);
		CompletableFuture<List<JSONObject>> userBadgesCompletableFuture =
			_supplyAsync(
				loadBadges, () -> _getUserBadgeJSONObjects(learnerUserId));
		CompletableFuture<List<JSONObject>> enrollmentsCompletableFuture =
			_supplyAsync(
				loadCompletedCourses,
				() -> _getEnrollmentJSONObjects(learnerUserId));
		CompletableFuture<List<JSONObject>> learningPathsCompletableFuture =
			_supplyAsync(
				showCompletedLearningPaths, this::_getLearningPathJSONObjects);

		JSONObject userAccountJSONObject = userAccountCompletableFuture.join();

		JSONObject publicProfileJSONObject = new JSONObject(
		).put(
			"image", userAccountJSONObject.optString("image")
		).put(
			"jobTitle", userAccountJSONObject.optString("jobTitle")
		).put(
			"name", userAccountJSONObject.getString("name")
		).put(
			"visible", visible
		);

		if (showEmailAddress) {
			publicProfileJSONObject.put(
				"emailAddress",
				userAccountJSONObject.getString("emailAddress"));
		}

		if (showCertifications) {
			publicProfileJSONObject.put(
				"certifications", certificationsCompletableFuture.join());
		}

		if (!loadBadges) {
			return publicProfileJSONObject;
		}

		Map<String, JSONObject> courseJSONObjects =
			coursesCompletableFuture.join();

		JSONObject badgesJSONObject = _getBadgesJSONObject(
			badgesCompletableFuture.join(), courseJSONObjects,
			userBadgesCompletableFuture.join());

		if (showBadges) {
			publicProfileJSONObject.put("badges", badgesJSONObject);
		}

		if (!loadCompletedCourses) {
			return publicProfileJSONObject;
		}

		Map<String, JSONObject> completedCourseJSONObjects =
			_getCompletedCourseJSONObjects(
				badgesJSONObject.getJSONArray("items"), courseJSONObjects,
				enrollmentsCompletableFuture.join());

		if (showCompletedCourses) {
			publicProfileJSONObject.put(
				"completedCourses", completedCourseJSONObjects.values());
		}

		if (showCompletedLearningPaths) {
			publicProfileJSONObject.put(
				"completedLearningPaths",
				_getCompletedLearningPathsJSONArray(
					completedCourseJSONObjects,
					learningPathsCompletableFuture.join()));
		}

		return publicProfileJSONObject;
	}

	public JSONObject getSettingsJSONObject(long userId) {
		JSONObject jsonObject = _fetchSettingsJSONObject(
			"r_lUserToP2S3PublicProfiles_userId eq '" + userId + "'");

		if (jsonObject == null) {
			return new JSONObject();
		}

		return jsonObject;
	}

	public synchronized JSONObject updateSettings(
		JSONObject jsonObject, long userId) {

		JSONObject bodyJSONObject = new JSONObject();

		for (String settingName : _SETTING_NAMES) {
			bodyJSONObject.put(settingName, jsonObject.getBoolean(settingName));
		}

		JSONObject settingsJSONObject = getSettingsJSONObject(userId);

		if (settingsJSONObject.isEmpty()) {
			post(
				_getAuthorization(),
				bodyJSONObject.put(
					"r_lUserToP2S3PublicProfiles_userId", userId
				).toString(),
				UriComponentsBuilder.fromPath(
					"/o/c/p2s3publicprofiles"
				).build(
				).toUri());
		}
		else {
			patch(
				_getAuthorization(), bodyJSONObject.toString(),
				UriComponentsBuilder.fromPath(
					"/o/c/p2s3publicprofiles/" +
						settingsJSONObject.getLong("id")
				).build(
				).toUri());
		}

		return getSettingsJSONObject(userId);
	}

	private JSONObject _fetchSettingsJSONObject(String filter) {
		List<JSONObject> jsonObjects = _getItemJSONObjects(
			StringBundler.concat(
				"externalReferenceCode,id,r_lUserToP2S3PublicProfiles_userId,",
				StringUtil.merge(_SETTING_NAMES)),
			filter, null, "/o/c/p2s3publicprofiles");

		if (jsonObjects.isEmpty()) {
			return null;
		}

		return jsonObjects.get(0);
	}

	private String _getAuthorization() {
		return _liferayOAuth2AccessTokenManager.getAuthorization(
			"liferay-learn-etc-spring-boot-oahs");
	}

	private List<JSONObject> _getBadgeJSONObjects() {
		return _getItemJSONObjects(
			"badge,id,r_p2s3QuizToP2S3Badges_c_p2s3QuizId,title", null, null,
			"/o/c/p2s3badges");
	}

	private JSONObject _getBadgesJSONObject(
		List<JSONObject> badgeJSONObjects,
		Map<String, JSONObject> courseJSONObjects,
		List<JSONObject> userBadgeJSONObjects) {

		Map<String, String> courseIds = new HashMap<>();

		for (Map.Entry<String, JSONObject> entry :
				courseJSONObjects.entrySet()) {

			JSONObject courseJSONObject = entry.getValue();

			for (Object quizId : courseJSONObject.getJSONArray("quizIds")) {
				courseIds.put(String.valueOf(quizId), entry.getKey());
			}
		}

		Map<Long, JSONObject> userBadgeJSONObjectsMap = new HashMap<>();

		for (JSONObject userBadgeJSONObject : userBadgeJSONObjects) {
			userBadgeJSONObjectsMap.put(
				userBadgeJSONObject.getLong("badgeId"), userBadgeJSONObject);
		}

		List<JSONObject> earnedBadgeJSONObjects = new ArrayList<>();
		int totalCount = 0;

		for (JSONObject badgeJSONObject : badgeJSONObjects) {
			JSONObject userBadgeJSONObject = userBadgeJSONObjectsMap.get(
				badgeJSONObject.getLong("id"));

			if (userBadgeJSONObject == null) {
				if (courseIds.containsKey(
						String.valueOf(
							badgeJSONObject.getLong(
								"r_p2s3QuizToP2S3Badges_c_p2s3QuizId")))) {

					totalCount++;
				}

				continue;
			}

			earnedBadgeJSONObjects.add(
				new JSONObject(
				).put(
					"courseId",
					courseIds.get(
						String.valueOf(userBadgeJSONObject.getLong("quizId")))
				).put(
					"dateEarned", userBadgeJSONObject.getString("dateCreated")
				).put(
					"id", badgeJSONObject.getLong("id")
				).put(
					"image",
					badgeJSONObject.getJSONObject(
						"badge"
					).getJSONObject(
						"link"
					).getString(
						"href"
					)
				).put(
					"title", badgeJSONObject.getString("title")
				));

			totalCount++;
		}

		earnedBadgeJSONObjects.sort(
			Comparator.comparing(
				(JSONObject earnedBadgeJSONObject) ->
					earnedBadgeJSONObject.getString("dateEarned")
			).reversed());

		return new JSONObject(
		).put(
			"items", new JSONArray(earnedBadgeJSONObjects)
		).put(
			"totalCount", totalCount
		);
	}

	private JSONArray _getCertificationsJSONArray(long userId) {
		JSONArray certificationsJSONArray = new JSONArray();

		JSONArray examResultsJSONArray =
			_examResultService.getPassedExamResultsJSONArray(userId);

		for (int i = 0; i < examResultsJSONArray.length(); i++) {
			JSONObject examResultJSONObject =
				examResultsJSONArray.getJSONObject(i);

			String date = examResultJSONObject.getString("date");

			LocalDate expirationLocalDate = LocalDate.parse(
				date.substring(0, 10)
			).plusYears(
				_CERTIFICATION_VALIDITY_YEARS
			);

			if (expirationLocalDate.isBefore(LocalDate.now())) {
				continue;
			}

			certificationsJSONArray.put(
				new JSONObject(
				).put(
					"date", date
				).put(
					"id", examResultJSONObject.getLong("id")
				).put(
					"testName", examResultJSONObject.getString("testName")
				));
		}

		return certificationsJSONArray;
	}

	private Map<String, JSONObject> _getCompletedCourseJSONObjects(
		JSONArray badgesJSONArray, Map<String, JSONObject> courseJSONObjects,
		List<JSONObject> enrollmentJSONObjects) {

		Map<String, String> badgeDates = new HashMap<>();

		for (int i = 0; i < badgesJSONArray.length(); i++) {
			JSONObject badgeJSONObject = badgesJSONArray.getJSONObject(i);

			if (badgeJSONObject.has("courseId")) {
				badgeDates.put(
					badgeJSONObject.getString("courseId"),
					badgeJSONObject.getString("dateEarned"));
			}
		}

		Map<String, JSONObject> completedCourseJSONObjects =
			new LinkedHashMap<>();

		for (JSONObject enrollmentJSONObject : enrollmentJSONObjects) {
			String courseId = String.valueOf(
				enrollmentJSONObject.getLong(
					"r_p2s3CourseToP2S3Enrollments_c_p2s3CourseId"));

			JSONObject courseJSONObject = courseJSONObjects.get(courseId);

			if (courseJSONObject == null) {
				continue;
			}

			String badgeDate = badgeDates.get(courseId);

			if ((badgeDate == null) &&
				!_isCompleted(
					courseJSONObject.getJSONArray("assetIds"),
					enrollmentJSONObject.optString("completedAssetIds"))) {

				continue;
			}

			completedCourseJSONObjects.put(
				courseId,
				new JSONObject(
				).put(
					"dateCompleted", badgeDate
				).put(
					"firstLessonPath",
					courseJSONObject.optString("firstLessonPath")
				).put(
					"id", courseJSONObject.getLong("id")
				).put(
					"title", courseJSONObject.getString("title")
				));
		}

		return completedCourseJSONObjects;
	}

	private JSONArray _getCompletedLearningPathsJSONArray(
		Map<String, JSONObject> completedCourseJSONObjects,
		List<JSONObject> learningPathJSONObjects) {

		JSONArray completedLearningPathsJSONArray = new JSONArray();

		for (JSONObject learningPathJSONObject : learningPathJSONObjects) {
			List<JSONObject> courseJSONObjects = new ArrayList<>();

			for (JSONObject learningPathStepJSONObject :
					_toJSONObjects(
						learningPathJSONObject.optJSONArray(
							"p2s3LearningPathToP2S3LearningPathSteps"))) {

				if (!StringUtil.equals(
						learningPathStepJSONObject.getJSONObject(
							"type"
						).getString(
							"key"
						),
						"course")) {

					continue;
				}

				courseJSONObjects.add(
					completedCourseJSONObjects.get(
						String.valueOf(
							learningPathStepJSONObject.getLong(
								"r_p2s3CourseToP2S3LPSteps_c_courseId"))));
			}

			if (courseJSONObjects.isEmpty() ||
				courseJSONObjects.contains(null)) {

				continue;
			}

			List<String> courseTitles = new ArrayList<>();
			List<String> dates = new ArrayList<>();

			for (JSONObject courseJSONObject : courseJSONObjects) {
				courseTitles.add(courseJSONObject.getString("title"));

				if (courseJSONObject.has("dateCompleted")) {
					dates.add(courseJSONObject.getString("dateCompleted"));
				}
			}

			JSONObject completedLearningPathJSONObject = new JSONObject(
			).put(
				"courseTitles", courseTitles
			).put(
				"id", learningPathJSONObject.getLong("id")
			).put(
				"title", learningPathJSONObject.getString("title")
			);

			if (dates.size() == courseJSONObjects.size()) {
				completedLearningPathJSONObject.put(
					"dateCompleted", Collections.max(dates));
			}

			completedLearningPathsJSONArray.put(
				completedLearningPathJSONObject);
		}

		return completedLearningPathsJSONArray;
	}

	private Map<String, JSONObject> _getCourseJSONObjects() {
		Map<String, JSONObject> courseJSONObjects = new HashMap<>();

		for (JSONObject courseJSONObject :
				_getItemJSONObjects(
					StringBundler.concat(
						"id,p2s3CourseToP2S3Modules.p2s3ModuleToP2S3Lessons.",
						"friendlyUrlPath,p2s3CourseToP2S3Modules.",
						"p2s3ModuleToP2S3Lessons.id,p2s3CourseToP2S3Modules.",
						"p2s3ModuleToP2S3Lessons.position,",
						"p2s3CourseToP2S3Modules.p2s3ModuleToP2S3Quizzes.id,",
						"p2s3CourseToP2S3Modules.position,title"),
					null,
					"p2s3CourseToP2S3Modules,p2s3ModuleToP2S3Lessons," +
						"p2s3ModuleToP2S3Quizzes",
					"/o/c/p2s3courses")) {

			List<String> lessonIds = new ArrayList<>();
			List<String> lessonPaths = new ArrayList<>();
			List<String> quizIds = new ArrayList<>();

			for (JSONObject moduleJSONObject :
					_toSortedJSONObjects(
						courseJSONObject.optJSONArray(
							"p2s3CourseToP2S3Modules"))) {

				for (JSONObject lessonJSONObject :
						_toSortedJSONObjects(
							moduleJSONObject.optJSONArray(
								"p2s3ModuleToP2S3Lessons"))) {

					lessonIds.add(
						String.valueOf(lessonJSONObject.getLong("id")));
					lessonPaths.add(
						lessonJSONObject.getString("friendlyUrlPath"));
				}

				for (JSONObject quizJSONObject :
						_toJSONObjects(
							moduleJSONObject.optJSONArray(
								"p2s3ModuleToP2S3Quizzes"))) {

					quizIds.add(String.valueOf(quizJSONObject.getLong("id")));
				}
			}

			JSONObject jsonObject = new JSONObject(
			).put(
				"assetIds",
				new JSONArray(
					lessonIds
				).putAll(
					quizIds
				)
			).put(
				"id", courseJSONObject.getLong("id")
			).put(
				"quizIds", quizIds
			).put(
				"title", courseJSONObject.getString("title")
			);

			if (!lessonPaths.isEmpty()) {
				jsonObject.put("firstLessonPath", lessonPaths.get(0));
			}

			courseJSONObjects.put(
				String.valueOf(courseJSONObject.getLong("id")), jsonObject);
		}

		return courseJSONObjects;
	}

	private List<JSONObject> _getEnrollmentJSONObjects(long userId) {
		return _getItemJSONObjects(
			"completedAssetIds,r_p2s3CourseToP2S3Enrollments_c_p2s3CourseId",
			StringBundler.concat(
				"r_lUserToP2S3Enrollments_userId eq '", userId,
				"' and r_p2s3CourseToP2S3Enrollments_c_p2s3CourseId ne '0' ",
				"and active eq true"),
			null, "/o/c/p2s3enrollments");
	}

	private List<JSONObject> _getItemJSONObjects(
		String fields, String filter, String nestedFields, String path) {

		UriComponentsBuilder uriComponentsBuilder =
			UriComponentsBuilder.fromPath(
				path
			).queryParam(
				"fields", "{fields}"
			).queryParam(
				"pageSize", "500"
			);

		Map<String, Object> uriVariables = new HashMap<>();

		uriVariables.put("fields", fields);

		if (filter != null) {
			uriComponentsBuilder.queryParam("filter", "{filter}");

			uriVariables.put("filter", filter);
		}

		if (nestedFields != null) {
			uriComponentsBuilder.queryParam(
				"nestedFields", "{nestedFields}"
			).queryParam(
				"nestedFieldsDepth", "2"
			);

			uriVariables.put("nestedFields", nestedFields);
		}

		return _toJSONObjects(
			new JSONObject(
				get(
					_getAuthorization(),
					uriComponentsBuilder.encode(
					).buildAndExpand(
						uriVariables
					).toUri())
			).getJSONArray(
				"items"
			));
	}

	private JSONObject _getJSONObject(String fields, String path) {
		return new JSONObject(
			get(
				_getAuthorization(),
				UriComponentsBuilder.fromPath(
					path
				).queryParam(
					"fields", fields
				).build(
				).toUri()));
	}

	private List<JSONObject> _getLearningPathJSONObjects() {
		return _getItemJSONObjects(
			StringBundler.concat(
				"id,p2s3LearningPathToP2S3LearningPathSteps.",
				"r_p2s3CourseToP2S3LPSteps_c_courseId,",
				"p2s3LearningPathToP2S3LearningPathSteps.type,title"),
			null, "p2s3LearningPathToP2S3LearningPathSteps",
			"/o/c/p2s3learningpaths");
	}

	private List<JSONObject> _getUserBadgeJSONObjects(long userId) {
		return _getItemJSONObjects(
			"badgeId,dateCreated,quizId",
			"r_lUserToP2S3UserBadges_userId eq '" + userId + "'", null,
			"/o/c/p2s3userbadges");
	}

	private boolean _isCompleted(
		JSONArray assetIdsJSONArray, String completedAssetIds) {

		if (assetIdsJSONArray.isEmpty()) {
			return false;
		}

		Set<Object> completedAssetIdsSet = new HashSet<>(
			Arrays.asList(StringUtil.split(completedAssetIds)));

		return completedAssetIdsSet.containsAll(assetIdsJSONArray.toList());
	}

	private <T> CompletableFuture<T> _supplyAsync(
		boolean load, Supplier<T> supplier) {

		if (!load) {
			return CompletableFuture.completedFuture(null);
		}

		return CompletableFuture.supplyAsync(supplier, _executorService);
	}

	private List<JSONObject> _toJSONObjects(JSONArray jsonArray) {
		List<JSONObject> jsonObjects = new ArrayList<>();

		if (jsonArray == null) {
			return jsonObjects;
		}

		for (int i = 0; i < jsonArray.length(); i++) {
			jsonObjects.add(jsonArray.getJSONObject(i));
		}

		return jsonObjects;
	}

	private List<JSONObject> _toSortedJSONObjects(JSONArray jsonArray) {
		List<JSONObject> jsonObjects = _toJSONObjects(jsonArray);

		jsonObjects.sort(
			Comparator.comparingInt(
				jsonObject -> jsonObject.optInt("position")));

		return jsonObjects;
	}

	private static final int _CERTIFICATION_VALIDITY_YEARS = 2;

	private static final String[] _SETTING_NAMES = {
		"showBadges", "showCertifications", "showCompletedCourses",
		"showCompletedLearningPaths", "showEmailAddress", "visible"
	};

	private static final ExecutorService _executorService =
		Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	private ExamResultService _examResultService;

	@Autowired
	private LiferayOAuth2AccessTokenManager _liferayOAuth2AccessTokenManager;

}
