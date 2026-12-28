package io.github.linnnnnn42.tagtunesa.plugins.script;

/**
 * One end of the line between the app and the plugins' process: takes messages (ScriptMessage) for
 * its side. Both sides have one; the service's is given the app's by connect().
 */
interface IScriptLink {
    void connect(IScriptLink app);

    /**
     * Takes the next part of a message, which is complete with the last one. Not oneway: returning
     * is what keeps the parts of a long message from filling binder's buffer.
     */
    void send(in byte[] part, boolean last);
}
