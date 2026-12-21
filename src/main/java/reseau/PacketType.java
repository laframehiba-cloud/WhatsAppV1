
package reseau;

public enum PacketType {

    LOGIN,
    LOGOUT,
    USER_LIST,

    TEXT_MESSAGE,
    FILE_MESSAGE,

    CALL_REQUEST,
    CALL_ACCEPT,
    CALL_REJECT,
    CALL_END,

    AUDIO_DATA,
    VIDEO_DATA,

    ERROR
}
