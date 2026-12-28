package services;

import modele.User;
import modele.Call;
import modele.CallType;

import java.util.ArrayList;
import java.util.List;

public class CallManager {

    private List<Call> calls;
    private int nextCallId;

    public CallManager() {
        calls = new ArrayList<>();
        nextCallId = 1;
    }

    public void startCall(User caller, User receiver, CallType type) {

        if (caller == null || receiver == null || type == null) {
            return;
        }

        Call call = new Call(nextCallId, type, caller, receiver);

        calls.add(call);

        nextCallId++;
    }

    public void acceptCall(Call call) {
        call.accept();
    }

    public void rejectCall(Call call) {
        call.reject();
    }

    public void endCall(Call call) {
        call.end();
    }

    public List<Call> getCalls() {
        return new ArrayList<>(calls);
    }
}