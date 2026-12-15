/*
 * Copyright 2014 http://Bither.net
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.bither.qrcode;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.Animation.AnimationListener;
import android.view.animation.AnimationUtils;
import android.widget.TextView;

import com.google.zxing.Result;

import net.bither.BitherSetting;
import net.bither.R;
import net.bither.bitherj.qrcode.QRCodeTransportPage;
import net.bither.bitherj.qrcode.QRCodeUtil;
import net.bither.bitherj.utils.Utils;
import net.bither.ui.base.DropdownMessage;
import net.bither.util.PlaySound;

import java.util.ArrayList;

public class ScanQRCodeTransportActivity extends ScanActivity {

	private int totalPage = 1;
	private ArrayList<QRCodeTransportPage> pages;
	private String lastResult;

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
        ibtnGallery.setVisibility(View.GONE);
		pages = new ArrayList<QRCodeTransportPage>();
		tv.setText(R.string.scan_qr_transport_init_label);
		flash();
		PlaySound.loadSound(R.raw.qr_code_scanned);
	}

	@Override
	public void handleResult(Result scanResult, Bitmap thumbnailImage,
			float thumbnailScaleFactor) {
		String result = scanResult.getText();
		PlaySound.play(R.raw.qr_code_scanned, null);
		QRCodeTransportPage page = QRCodeTransportPage
				.formatQrCodeTransport(result);
		pages.add(page);
		totalPage = page.getSumPage();
		if (page.getCurrentPage() < totalPage - 1) {
			String str = String.format(
					getString(R.string.scan_qr_transport_page_label),
					pages.size() + 1, totalPage);
			tv.setText(str);
			startScan();
		} else {
			complete();
		}
	}

	private void complete() {
		try {
			String string = QRCodeTransportPage.qrCodeTransportToString(pages);
			Intent intent = getIntent();
			intent.putExtra(INTENT_EXTRA_RESULT, string);
			setResult(RESULT_OK, getIntent());
		} catch (Exception e) {
			e.printStackTrace();
			setResult(RESULT_CANCELED);
		}
		finish();
	}

    @Override
    public boolean resultValid(String result) {
        boolean repeated = Utils.compareString(result, lastResult);
        lastResult = result;
        if (!repeated) {
            shake();
        }
        boolean monitor = Utils.compareString(getIntent().getStringExtra(
                BitherSetting.INTENT_REF.TITLE_STRING),
                getString(R.string.scan_for_all_addresses_in_bither_cold_title));
        if (monitor && result != null && (result.startsWith(QRCodeUtil.OLD_HD_MONITOR_QR_PREFIX)
                || result.startsWith(QRCodeUtil.HD_MONITOR_QR_PREFIX))) {
            if (!repeated) {
                DropdownMessage.showDropdownMessage(this, R.string.scan_monitor_requires_normal);
            }
            return false;
        }
        QRCodeTransportPage page;
        try {
            page = QRCodeTransportPage.formatQrCodeTransport(result);
        } catch (RuntimeException e) {
            page = null;
        }
        if (page == null || (!pages.isEmpty() && page.getSumPage() != totalPage)) {
            if (!repeated) {
                DropdownMessage.showDropdownMessage(this, R.string.scan_qr_transport_invalid);
            }
            return false;
        }
        if (page.getCurrentPage() != pages.size()) {
            if (!repeated) {
                DropdownMessage.showDropdownMessage(this, getString(
                        R.string.scan_qr_transport_wrong_page, pages.size() + 1,
                        page.getCurrentPage() + 1));
            }
            return false;
        }
        return true;
    }

	private void flash() {
		tv.clearAnimation();
		tv.startAnimation(AnimationUtils.loadAnimation(this,
				R.anim.scanner_label_flash));
	}

	private void shake() {
		runOnUiThread(new Runnable() {
			@Override
			public void run() {
				vibrate();
				tv.clearAnimation();
				Animation anim = AnimationUtils.loadAnimation(
						ScanQRCodeTransportActivity.this,
						R.anim.password_wrong_warning);
				anim.setAnimationListener(new AnimationListener() {

					@Override
					public void onAnimationStart(Animation animation) {
					}

					@Override
					public void onAnimationRepeat(Animation animation) {
					}

					@Override
					public void onAnimationEnd(Animation animation) {
						flash();
					}
				});
				tv.startAnimation(anim);
			}
		});
	}
}
