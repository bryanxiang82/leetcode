// 75. Sort Colors
// https://leetcode.com/problems/sort-colors/

import java.util.*;

public class Solution {
    public static void main(String[] args) {
        Solution s = new Solution();
        int[] nums = {2,0,2,1,1,0};
        System.out.println(sortColors(nums));
    }
    public void sortColors(int[] nums) {
        if (nums == null || nums.length == 0) return;
        int n = nums.length;
        int left = 0;
        int right = n-1;
        int i = 0;
        while(i <= right) {
            if(nums[i] == 0) {
                swap(nums, i, left);
                left++;
                i++;
            }else if(nums[i] == 2) {
                swap(nums, i, right);
                right--;
            }else{
                i++;
            }
        }

    }
    private void swap(int[] nums, int i, int j) {
        int temp = nums[i];
        nums[i] = nums[j];
        nums[j] = temp;
    }

}
