/*
 * Licensed under the Apache License, Version 2.0 (the “License”);
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an “AS IS” BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.crapi.service.Impl;

import com.crapi.constant.UserMessage;
import com.crapi.entity.ProfileVideo;
import com.crapi.entity.User;
import com.crapi.entity.UserDetails;
import com.crapi.enums.ERole;
import com.crapi.exception.CRAPIExceptionHandler;
import com.crapi.exception.IOExceptionHandler;
import com.crapi.model.CRAPIResponse;
import com.crapi.model.VideoForm;
import com.crapi.repository.ProfileVideoRepository;
import com.crapi.repository.UserDetailsRepository;
import com.crapi.service.ProfileService;
import com.crapi.service.UserService;
import com.crapi.utils.ProfileValidator;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
public class ProfileServiceImpl implements ProfileService {

  @Autowired UserService userService;
  @Autowired ProfileVideoRepository profileVideoRepository;
  @Autowired UserDetailsRepository userDetailsRepository;

  /**
   * @param file profile image
   * @param request getting jwt token for user from request header
   * @return upload user image in database as BLOB data
   */
  @Transactional
  @Override
  public UserDetails uploadProfilePicture(MultipartFile file, HttpServletRequest request) {
    User user;
    UserDetails userDetails;
    try {
      user = userService.getUserFromToken(request);
      userDetails = userDetailsRepository.findByUser_id(user.getId());
      if (userDetails != null && ProfileValidator.validateFile(file) != null) {
        userDetails.setPicture(file.getBytes());
      } else {
        userDetails = new UserDetails();
        userDetails.setAvailable_credit(100.0);
        userDetails.setPicture(file.getBytes());
        userDetails.setUser(user);
      }
      userDetailsRepository.save(userDetails);
      return userDetails;
    } catch (IOException exception) {
      log.error("unable to upload image -> Message: %d", exception);
      throw new IOExceptionHandler(ProfileServiceImpl.class, UserMessage.CUSTOM_IO_EXCEPTION);
    }
  }

  /**
   * @param file profile video
   * @param request getting jwt token for user from request header
   * @return upload user video in database as BLOB data
   */
  @Transactional
  @Override
  public ProfileVideo uploadProfileVideo(MultipartFile file, HttpServletRequest request) {
    ProfileVideo profileVideo;
    String conversionParam = "-v codec h264";
    User user;
    try {
      user = userService.getUserFromToken(request);
      profileVideo = profileVideoRepository.findByUser_id(user.getId());
      if (profileVideo != null) {
        profileVideo.setVideo(file.getBytes());
        profileVideo.setConversion_params(conversionParam);
        profileVideo.setVideo_name(file.getOriginalFilename());
      } else {
        profileVideo = new ProfileVideo(file.getOriginalFilename(), file.getBytes(), user);
        profileVideo.setConversion_params(conversionParam);
      }
      profileVideoRepository.save(profileVideo);
      return profileVideo;
    } catch (IOException exception) {
      log.error("unable to upload video -> Message: {} ", exception);
      throw new IOExceptionHandler(ProfileServiceImpl.class, UserMessage.CUSTOM_IO_EXCEPTION);
    }
  }

  /**
   * @param videoId
   * @param request getting jwt token for user from request header
   * @return get profile video details.
   */
  @Transactional
  @Override
  public ProfileVideo getProfileVideo(Long videoId, HttpServletRequest request) {
    User user;
    ProfileVideo profileVideo;
    user = userService.getUserFromToken(request);
    profileVideo = profileVideoRepository.findByUser_id(user.getId());
    if (profileVideo != null) {
      if (Objects.equals(profileVideo.getId(), videoId)) {
        return profileVideo;
      }
    }
    throw new CRAPIExceptionHandler(UserMessage.VIDEO_NOT_FOUND, 404);
  }

  /**
   * @param videoForm
   * @param request getting jwt token for user from request header
   * @return its change user profile object and return success message.
   */
  @Transactional
  @Override
  public ProfileVideo updateProfileVideo(
      Long videoId, VideoForm videoForm, HttpServletRequest request) {
    User user;
    ProfileVideo profileVideo;
    user = userService.getUserFromToken(request);
    profileVideo = profileVideoRepository.findByUser_id(user.getId());
    if (profileVideo != null && Objects.equals(profileVideo.getId(), videoId)) {
      profileVideo.setVideo_name(videoForm.getVideoName());
      profileVideo.setConversion_params(
          (videoForm.getConversion_params() != null
              ? videoForm.getConversion_params()
              : profileVideo.getConversion_params()));
      profileVideoRepository.save(profileVideo);
      return profileVideo;
    }
    throw new CRAPIExceptionHandler(UserMessage.SORRY_DIDNT_GET_PROFILE + user.getEmail(), 404);
  }

  /**
   * @param videoId
   * @param request
   * @return boolean for delete object it perform by admin
   */
  @Transactional
  @Override
  public CRAPIResponse deleteProfileVideo(Long videoId, HttpServletRequest request) {
    User user = userService.getUserFromToken(request);
    ProfileVideo profileVideo = profileVideoRepository.findByUser_id(user.getId());
    if (profileVideo != null && Objects.equals(profileVideo.getId(), videoId)) {
      return new CRAPIResponse(UserMessage.THIS_IS_ADMIN_FUNCTION, 403);
    }
    throw new CRAPIExceptionHandler(UserMessage.SORRY_DIDNT_GET_PROFILE, 404);
  }

  /**
   * @param videoId
   * @param request
   * @return boolean for delete object if perform by admin
   */
  @Transactional
  @Override
  public CRAPIResponse deleteAdminProfileVideo(Long videoId, HttpServletRequest request) {
    User user = userService.getUserFromToken(request);
    if (user.getRole() != ERole.ROLE_ADMIN) {
      return new CRAPIResponse(UserMessage.THIS_IS_ADMIN_FUNCTION, 403);
    }
    Optional<ProfileVideo> optionalProfileVideo = profileVideoRepository.findById(videoId);
    if (optionalProfileVideo.isPresent()) {
      profileVideoRepository.delete(optionalProfileVideo.get());
      return new CRAPIResponse(UserMessage.VIDEO_DELETED_SUCCESS_MESSAGE, 200);
    }
    throw new CRAPIExceptionHandler(UserMessage.SORRY_DIDNT_GET_PROFILE, 404);
  }

  /**
   * @param videoId
   * @return fetching profile object by user id and performing the operation according to conversion
   *     param
   */
  @Transactional
  @Override
  public CRAPIResponse convertVideo(Long videoId, HttpServletRequest request) {
    String xForwardedHost = request.getHeader("x-forwarded-host");
    if (xForwardedHost != null) {
      return new CRAPIResponse(UserMessage.CONVERT_VIDEO_INTERNAL_USE_ONLY, 403);
    }
    if (videoId == null || videoId <= 0) {
      return new CRAPIResponse(UserMessage.CONVERT_VIDEO_PARAM_IS_MISSING, 400);
    }

    User user = userService.getUserFromToken(request);
    ProfileVideo profileVideo = profileVideoRepository.findByUser_id(user.getId());
    if (profileVideo == null || !Objects.equals(profileVideo.getId(), videoId)) {
      return new CRAPIResponse(UserMessage.VIDEO_NOT_FOUND, 404);
    }
    if (!"-v codec h264".equals(profileVideo.getConversion_params())) {
      return new CRAPIResponse(UserMessage.VIDEO_CONVERSION_UNSUPPORTED, 400);
    }
    return new CRAPIResponse(UserMessage.VIDEO_CONVERSION_ACCEPTED, 200);
  }
}
