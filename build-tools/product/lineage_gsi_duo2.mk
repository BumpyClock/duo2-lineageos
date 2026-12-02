include device/phh/treble/treble_arm64_bvN.mk
$(call inherit-product, device/duo2/gsi/posture/product.mk)

PRODUCT_NAME := lineage_gsi_duo2
PRODUCT_DEVICE := duo2_gsi
PRODUCT_MODEL := Surface Duo 2
PRODUCT_SYSTEM_MODEL := Surface Duo 2
PRODUCT_BRAND := Microsoft
PRODUCT_SYSTEM_BRAND := Microsoft
PRODUCT_MANUFACTURER := Microsoft
PRODUCT_DEFAULT_DEV_CERTIFICATE := device/duo2/duo2_gsi/keys/releasekey
PRODUCT_SYSTEM_PROPERTIES += persist.sys.fuse.bpf.override=false

PRODUCT_PACKAGES += DuoCamera duo2_camera_components.xml duo2_framework_compatibility_matrix.5.xml

PRODUCT_COPY_FILES += device/duo2/duo2_gsi/ueventd.surfaceduo2.rc:root/ueventd.surfaceduo2.rc

PRODUCT_SYSTEM_PROPERTIES += ro.surface_flinger.set_idle_timer_ms=3000
