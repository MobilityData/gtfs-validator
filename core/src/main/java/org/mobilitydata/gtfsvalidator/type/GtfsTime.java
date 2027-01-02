/*
 * Copyright 2020 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.mobilitydata.gtfsvalidator.type;

/**
 * Represents GTFS time.
 *
 * <p>The time is measured from "noon minus 12h" of the service day (effectively midnight except for
 * days on which daylight savings time changes occur).
 */
public class GtfsTime implements Comparable<GtfsTime> {
  private final int secondsSinceMidnight;

  private GtfsTime(int secondsSinceMidnight) {
    this.secondsSinceMidnight = secondsSinceMidnight;
  }

  public static GtfsTime fromHourMinuteSecond(int hour, int minute, int second) {
    if (hour < 0) {
      throw new IllegalArgumentException("Negative hour: " + hour);
    }
    if (minute < 0 || minute >= 60) {
      throw new IllegalArgumentException("Invalid minute: " + minute);
    }
    if (second < 0 || second >= 60) {
      throw new IllegalArgumentException("Invalid second: " + second);
    }
    return new GtfsTime(hour * 3600 + minute * 60 + second);
  }

  public static GtfsTime fromSecondsSinceMidnight(int secondsSinceMidnight) {
    return new GtfsTime(secondsSinceMidnight);
  }

  /**
   * Returns a GtfsTime object from its string representation, such as 12:02:34.
   *
   * @param time the time in H:MM:SS, HH:MM:SS or HHH:MM:SS format
   * @return GtfsTime object
   */
  public static GtfsTime fromString(String time) {
    int len = time.length();
    if (len < 7 || len > 9 || time.charAt(len - 6) != ':' || time.charAt(len - 3) != ':') {
      throw invalidFormat(time);
    }

    int hour =
        switch (len) {
          // H:MM:SS
          case 7 -> digit(time, 0);
          // HH:MM:SS
          case 8 -> digit(time, 0) * 10 + digit(time, 1);
          // HHH:MM:SS
          default -> digit(time, 0) * 100 + digit(time, 1) * 10 + digit(time, 2);
        };
    int minute = digit(time, len - 5) * 10 + digit(time, len - 4);
    int second = digit(time, len - 2) * 10 + digit(time, len - 1);

    if (minute >= 60) {
      throw new IllegalArgumentException("Invalid minute: " + minute);
    }
    if (second >= 60) {
      throw new IllegalArgumentException("Invalid second: " + second);
    }

    return new GtfsTime(hour * 3600 + minute * 60 + second);
  }

  private static int digit(String time, int index) {
    int digit = (char) (time.charAt(index) - '0');
    if (digit > 9) {
      throw invalidFormat(time);
    }
    return digit;
  }

  private static IllegalArgumentException invalidFormat(String time) {
    return new IllegalArgumentException(
        "Time must have H:MM:SS, HH:MM:SS or HHH:MM:SS format: " + time);
  }

  public int getSecondsSinceMidnight() {
    return secondsSinceMidnight;
  }

  public int getHour() {
    return secondsSinceMidnight / 3600;
  }

  public int getMinute() {
    return (secondsSinceMidnight / 60) % 60;
  }

  public int getSecond() {
    return secondsSinceMidnight % 60;
  }

  public String toHHMMSS() {
    return String.format("%02d:%02d:%02d", getHour(), getMinute(), getSecond());
  }

  @Override
  public String toString() {
    return toHHMMSS();
  }

  @Override
  public int compareTo(GtfsTime other) {
    return Integer.compare(secondsSinceMidnight, other.secondsSinceMidnight);
  }

  @Override
  public boolean equals(Object anObject) {
    if (this == anObject) {
      return true;
    }
    if (anObject instanceof GtfsTime) {
      return compareTo((GtfsTime) anObject) == 0;
    }
    return false;
  }

  @Override
  public int hashCode() {
    return Integer.hashCode(secondsSinceMidnight);
  }

  public boolean isAfter(GtfsTime other) {
    return secondsSinceMidnight > other.secondsSinceMidnight;
  }

  public boolean isBefore(GtfsTime other) {
    return secondsSinceMidnight < other.secondsSinceMidnight;
  }
}
