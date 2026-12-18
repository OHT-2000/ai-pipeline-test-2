package com.marketplace.privacy.domain;

/**
 * Removes stored media objects during anonymization (FR-1306, RULE-1303).
 */
public interface MediaRemoval {

    /**
     * Deletes one stored object if it is present.
     *
     * @param relativePath server-generated relative path
     * @return true when the object is gone afterwards
     */
    boolean remove(String relativePath);
}
