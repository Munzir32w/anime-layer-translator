use std::ffi::c_void;

#[no_mangle]
pub extern "system" fn Java_com_animelayer_translator_core_NativeBridge_nativeAbiVersion(
    _env: *mut c_void,
    _this: *mut c_void,
) -> i32 {
    1
}
