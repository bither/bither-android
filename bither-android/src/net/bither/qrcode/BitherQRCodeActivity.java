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
import android.os.Bundle;
import android.support.v4.app.Fragment;
import android.support.v4.app.FragmentManager;
import android.support.v4.app.FragmentStatePagerAdapter;
import android.support.v4.view.ViewPager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import net.bither.BitherSetting;
import net.bither.R;
import net.bither.activity.cold.BitpieColdSignChangeCoinActivity;
import net.bither.activity.cold.SignTxActivity;
import net.bither.bitherj.core.AddressManager;
import net.bither.bitherj.core.BitpieHDAccountCold;
import net.bither.bitherj.qrcode.QRCodeBitpieColdSignMessage;
import net.bither.bitherj.qrcode.QRCodeEnodeUtil;
import net.bither.bitherj.qrcode.QRCodeUtil;
import net.bither.bitherj.utils.Utils;
import net.bither.fragment.QrCodeFragment;
import net.bither.fragment.QrCodeFragment.QrCodeFragmentDelegate;
import net.bither.ui.base.DropdownMessage;
import net.bither.ui.base.SwipeRightFragmentActivity;
import net.bither.ui.base.dialog.DialogQRCodeOption;
import net.bither.ui.base.listener.IBackClickListener;

import java.util.ArrayList;
import java.util.List;

public class BitherQRCodeActivity extends SwipeRightFragmentActivity implements DialogQRCodeOption.ISwitchQRCode {
    private static final String STATE_USE_OLD_QR = "use_old_qr";

    private List<String> contents;
    private List<String> oldContents;
    private boolean hasChangeAddress = false;
    private ViewPager pager;
    private TextView tvTitle;
    private LinearLayout llFirstAddress;
    private TextView tvFirstAddress;
    private ImageView ivSeparator;
    private ImageButton btnSwitch;
    private boolean useOldQr;
    private boolean hasOldQRCode;
    private QRCodeBitpieColdSignMessage.SignMessageType signMessageType;
    private boolean isFeeTx;
    private boolean isOnlyGetXpub;

    private QRFragmentPagerAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_code);
        Intent intent = getIntent();
        String codeString = null;
        String oldString = null;
        if (intent != null && intent.getExtras() != null) {
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.QR_CODE_STRING)) {
                codeString = intent.getExtras().getString(BitherSetting.INTENT_REF.QR_CODE_STRING);
            }
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.OLD_QR_CODE_STRING)) {
                oldString = intent.getExtras().getString(BitherSetting.INTENT_REF.OLD_QR_CODE_STRING);
            }
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.QR_CODE_HAS_CHANGE_ADDRESS_STRING)) {
                hasChangeAddress = intent.getExtras().getBoolean(BitherSetting.INTENT_REF.QR_CODE_HAS_CHANGE_ADDRESS_STRING);
            }
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.BITPIE_COLD_SIGN_MESSAGE_TYPE_STRING)) {
                signMessageType = QRCodeBitpieColdSignMessage.getSignMessageType(intent.getExtras().getInt(BitherSetting.INTENT_REF.BITPIE_COLD_SIGN_MESSAGE_TYPE_STRING, 0));
            }
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.BITPIE_COLD_SIGN_FEE_TX_STRING)) {
                isFeeTx = intent.getExtras().getBoolean(BitherSetting.INTENT_REF.BITPIE_COLD_SIGN_FEE_TX_STRING, false);
            }
            if (intent.getExtras().containsKey(BitherSetting.INTENT_REF.BITPIE_COLD_CHANGE_COIN_IS_ONLY_GET_XPUB_STRING)) {
                isOnlyGetXpub = intent.getExtras().getBoolean(BitherSetting.INTENT_REF.BITPIE_COLD_CHANGE_COIN_IS_ONLY_GET_XPUB_STRING, false);
            }
        }
        hasOldQRCode = !Utils.isEmpty(oldString) || hasChangeAddress;
        if (!Utils.isEmpty(oldString)) {
            this.oldContents = QRCodeUtil.getQrCodeStringList(QRCodeEnodeUtil.oldEncodeQrCodeString(oldString));
        }
        if (Utils.isEmpty(codeString)) {
            super.finish();
            overridePendingTransition(0, 0);
        } else {
            useOldQr = oldContents != null && savedInstanceState != null
                    && savedInstanceState.getBoolean(STATE_USE_OLD_QR);
            if (signMessageType != null) {
                this.contents = new ArrayList<>();
                contents.add(codeString);
            } else {
                this.contents = QRCodeUtil.getQrCodeStringList(QRCodeUtil.encodeQrCodeString(codeString));
            }
            initView();
            String title = getTitleString();
            if (!Utils.isEmpty(title)) {
                tvTitle.setText(title);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putBoolean(STATE_USE_OLD_QR, useOldQr);
        super.onSaveInstanceState(outState);
    }

    private void initView() {
        findViewById(R.id.ibtn_cancel).setOnClickListener(new IBackClickListener());
        ivSeparator = (ImageView) findViewById(R.id.iv_separator);
        btnSwitch = (ImageButton) findViewById(R.id.ibtn_switch);
        btnSwitch.setOnClickListener(switchClickListener);
        pager = (ViewPager) findViewById(R.id.pager);
        tvTitle = (TextView) findViewById(R.id.tv_title);
        tvFirstAddress = findViewById(R.id.tv_first_address);
        llFirstAddress = findViewById(R.id.ll_first_address);
        mTouchView.addIgnoreView(pager);
        if (hasOldQRCode) {
            ivSeparator.setVisibility(View.VISIBLE);
            btnSwitch.setVisibility(View.VISIBLE);
        } else {
            ivSeparator.setVisibility(View.INVISIBLE);
            btnSwitch.setVisibility(View.INVISIBLE);
        }
        if (signMessageType == QRCodeBitpieColdSignMessage.SignMessageType.LoginSign) {
            if (AddressManager.getInstance().hasBitpieHDAccountCold()) {
                tvFirstAddress.setText(AddressManager.getInstance().getBitpieHDAccountCold().getFirstAddressFromDb());
                llFirstAddress.setVisibility(View.VISIBLE);
            }
        }
        adapter = new QRFragmentPagerAdapter(getSupportFragmentManager());
        pager.setAdapter(adapter);
        pager.setOffscreenPageLimit(1);
        refresh();

    }

    private void refresh() {
        boolean firestIn = pageContentList.size() == 0;
        if (!useOldQr) {
            pageContentList.clear();
            pageContentList.addAll(this.contents);
            if (!firestIn) {
                DropdownMessage.showDropdownMessage(BitherQRCodeActivity.this, R.string.use_new_version_qrcode);
            }
        } else {
            pageContentList.clear();
            pageContentList.addAll(this.oldContents);

            if (!firestIn) {
                DropdownMessage.showDropdownMessage(BitherQRCodeActivity.this, R.string.use_old_version_qrcode);
            }
        }

        adapter.notifyDataSetChanged();


    }

    private View.OnClickListener switchClickListener = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            if (hasChangeAddress) {
                DropdownMessage.showDropdownMessage(BitherQRCodeActivity.this, R.string.old_version_no_support_change_adress);
            } else {
                new DialogQRCodeOption(BitherQRCodeActivity.this, BitherQRCodeActivity.this).show();
            }
        }
    };

    protected void complete() {
        if (isFeeTx) {
            Intent intent = new Intent(this, SignTxActivity.class);
            startActivity(intent);
        } else if (signMessageType != null && signMessageType == QRCodeBitpieColdSignMessage.SignMessageType.ChangeCoinGetXpub && !isOnlyGetXpub) {
            Intent intent = new Intent(this, BitpieColdSignChangeCoinActivity.class);
            startActivity(intent);
        }
        super.finish();
    }

    protected String getCompleteButtonTitle() {
        if (isFeeTx) {
            return getString(R.string.bitpie_signed_send_tx);
        } else if (signMessageType != null && signMessageType == QRCodeBitpieColdSignMessage.SignMessageType.ChangeCoinGetXpub && !isOnlyGetXpub) {
            return getString(R.string.bitpie_signed_message_change_coin);
        } else {
            return getString(R.string.complete);
        }
    }

    protected String getTitleString() {
        String title = null;
        Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {
            title = intent.getExtras().getString(BitherSetting.INTENT_REF.TITLE_STRING);
        }
        return title;
    }

    private class FragmentDelegate implements QrCodeFragmentDelegate {
        private int index;
        private List<String> mContents;

        public FragmentDelegate(List<String> paramContents, int index) {
            this.mContents = paramContents;
            this.index = index;
        }

        @Override
        public String getContent() {
            return this.mContents.get(index);
        }

        @Override
        public void btnPressed() {
            if (pageIndex() < pageCount() - 1) {
                pager.setCurrentItem(pager.getCurrentItem() + 1, true);
            } else {
                complete();
            }
        }

        @Override
        public String getButtonTitle() {
            if (pageIndex() < pageCount() - 1) {
                return getString(R.string.next_page);
            } else {
                return getCompleteButtonTitle();
            }
        }

        @Override
        public int pageIndex() {
            return index;
        }

        @Override
        public int pageCount() {
            return this.mContents.size();
        }
    }

    private List<String> pageContentList = new ArrayList<String>();

    private class QRFragmentPagerAdapter extends FragmentStatePagerAdapter {

        public QRFragmentPagerAdapter(FragmentManager fragmentManager) {
            super(fragmentManager);
        }

        @Override
        public int getItemPosition(Object object) {
            return POSITION_NONE;
        }

        @Override
        public int getCount() {
            return pageContentList.size();
        }

        @Override
        public Fragment getItem(int index) {
            return new QrCodeFragment();
        }

        @Override
        public Object instantiateItem(ViewGroup container, int index) {
            // Restored fragments skip getItem() and need a delegate from the new activity.
            QrCodeFragment page = (QrCodeFragment) super.instantiateItem(container, index);
            page.setDelegate(new FragmentDelegate(pageContentList, index));
            return page;
        }

    }

    @Override
    public void switchQRCode() {
        useOldQr = !useOldQr;
        refresh();

    }
}
