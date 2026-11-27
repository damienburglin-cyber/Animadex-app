package fr.animadex.app.core;

/* Whether the phone has an active network (ConnectivityManager on the phone). */
public interface NetState {
    boolean online();
}
