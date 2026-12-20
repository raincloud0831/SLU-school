package com.slu.campus.ui.scan

import com.journeyapps.barcodescanner.CaptureActivity

/**
 * ZXing's default CaptureActivity is declared as sensorLandscape in its library manifest.
 * This subclass is declared portrait in our manifest so scanning stays vertical and
 * CaptureManager.lockOrientation() locks to portrait as well.
 */
class PortraitCaptureActivity : CaptureActivity()
