PRODUCT_COPY_FILES += \
    device/duo2/gsi/posture/duo2-device-state.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/devicestate/duo2-device-state.xml

PRODUCT_PACKAGE_OVERLAYS += device/duo2/gsi/posture/overlay
PRODUCT_ENFORCE_RRO_EXCLUDED_OVERLAYS += device/duo2/gsi/posture/overlay
$(call inherit-product, $(SRC_TARGET_DIR)/product/window_extensions_base.mk)

PRODUCT_PACKAGES += DuoPosture
