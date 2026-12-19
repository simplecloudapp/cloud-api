package app.simplecloud.api.internal.networkcopy;

import java.time.Duration;

/**
 * One snapshot load.
 *
 * @param number the load's place among all loads of the synchronizer, counted from 1
 * @param reason why the client loads, for the Controller's logs
 * @param delay  how long the load waits before its request
 */
record Load(long number, LoadReason reason, Duration delay) {
}
