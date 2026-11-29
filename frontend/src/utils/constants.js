const envServerUrl =
  typeof import.meta !== "undefined" && import.meta.env
    ? import.meta.env.VITE_SERVER_URL
    : undefined;

const envSocketUrl =
  typeof import.meta !== "undefined" && import.meta.env
    ? import.meta.env.VITE_SOCKET_URL
    : undefined;

export const HOST =
  typeof envServerUrl === "string" && envServerUrl.trim().length > 0
    ? envServerUrl.trim().replace(/\/+$/, "")
    : "";

export const SOCKET_URL =
  typeof envSocketUrl === "string" && envSocketUrl.trim().length > 0
    ? envSocketUrl.trim()
    : HOST
      ? `${HOST}/ws`
      : "/ws";

export const AUTH_ROUTES = "/api/auth";
export const CSRF_ROUTE = `${AUTH_ROUTES}/csrf`;
export const SIGNUP_ROUTES = `${AUTH_ROUTES}/signup`;
export const LOGIN_ROUTE = `${AUTH_ROUTES}/login`;
export const LOGOUT_ROUTE = `${AUTH_ROUTES}/logout`;

export const USER_ROUTES = "/api/user";
export const GET_USER_INFO = `${USER_ROUTES}/info`;
export const UPDATE_PROFILE_ROUTE = `${USER_ROUTES}/update-profile`;
export const ADD_PROFILE_IMAGE_ROUTE = `${USER_ROUTES}/add-profile-image`;
export const REMOVE_PROFILE_IMAGE_ROUTE = `${USER_ROUTES}/remove-profileImage`;
export const BLOCK_USER_ROUTE = `${USER_ROUTES}/block`;
export const UNBLOCK_USER_ROUTE = `${USER_ROUTES}/unblock`;
export const MUTE_CONVERSATION_ROUTE = `${USER_ROUTES}/mute`;

export const CONTACTS_ROUTES = "/api/contacts";
export const SEARCH_CONTACTS_ROUTES = `${CONTACTS_ROUTES}/search`;
export const GET_DM_CONTACTS_ROUTES = `${CONTACTS_ROUTES}/dm-list`;
export const GET_ALL_CONTACTS = `${CONTACTS_ROUTES}/get-all-contacts`;
export const GET_SPECIFIC_USER = `${CONTACTS_ROUTES}/find-user`;

export const MESSAGES_ROUTES = "/api/messages";
export const GET_ALL_MESSAGES_ROUTE = `${MESSAGES_ROUTES}/get-messages`;
export const UPLOAD_FILE_ROUTE = `${MESSAGES_ROUTES}/upload-file`;
export const MARK_CONVERSATION_READ_ROUTE = `${MESSAGES_ROUTES}/mark-read`;
export const GET_SHARED_FILES_ROUTE = `${MESSAGES_ROUTES}/shared-files`;

export const CHANNEL_ROUTES = "/api/channels";
export const CREATE_CHANNEL_ROUTE = `${CHANNEL_ROUTES}/create-channel`;
export const GET_USER_CHANNELS_ROUTE = `${CHANNEL_ROUTES}/user-channels`;
export const GET_CHANNEL_MESSAGES = `${CHANNEL_ROUTES}/get-channel-messages`;
export const ADD_CHANNEL_MEMBERS_ROUTE = CHANNEL_ROUTES;
export const LEAVE_CHANNEL_ROUTE = CHANNEL_ROUTES;
