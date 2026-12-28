/*
 * Copyright (c) 2015, Michael Neuweiler
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * * Redistributions of source code must retain the above copyright notice, this
 *   list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright notice,
 *   this list of conditions and the following disclaimer in the documentation
 *   and/or other materials provided with the distribution.
 *
 * * Neither the name of CarrierCommander nor the names of its
 *   contributors may be used to endorse or promote products derived from
 *   this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 */

package net.carriercommander.network.client;

import com.jme3.math.Vector3f;
import net.carriercommander.objects.GameItem;

/**
 * Bookkeeping for one replicated item of a remote player: the last state the
 * owner reported plus the time it was received, so {@link SceneManager} can
 * dead-reckon the item between updates and detect ghosts.
 */
public class RemoteItem {

        private final GameItem item;
        private final Vector3f lastLocation = new Vector3f();
        private final Vector3f lastVelocity = new Vector3f();
        private float lastUpdateTime;

        public RemoteItem(GameItem item) {
                this.item = item;
        }

        public GameItem getItem() {
                return item;
        }

        public void update(float time, Vector3f location, Vector3f velocity) {
                lastLocation.set(location);
                lastVelocity.set(velocity);
                lastUpdateTime = time;
        }

        /**
         * Advance the item's position by its last known velocity (dead
         * reckoning) and return how far it drifted from the authoritative
         * position, so the caller can decide whether to snap or interpolate.
         */
        public Vector3f deadReckon(float time, float maxSpeed) {
                float age = time - lastUpdateTime;
                Vector3f predicted = lastVelocity.clone();
                float speed = predicted.length();
                if (speed > maxSpeed) {
                        predicted.multLocal(maxSpeed / speed);
                }
                predicted.multLocal(age);
                lastLocation.addLocal(predicted);
                return predicted;
        }

        public float getLastUpdateTime() {
                return lastUpdateTime;
        }

        public Vector3f getLastLocation() {
                return lastLocation;
        }

        public Vector3f getLastVelocity() {
                return lastVelocity;
        }
}